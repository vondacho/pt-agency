# 0009 Domain events on NATS JetStream

**Status:** Accepted, 2026-12-09.

## Context

pta-booking's domain events reach the services that act on them: pta-customer counts the sessions of a pass
(`SubscriptionCharged`, `SubscriptionCredited`), pta-invoicing refunds a paid session cancelled in time
(`PaidBookingCancelled`). They went through RabbitMQ: a topic exchange `pta.booking` (routing key: the event's type), a
queue per consumer with a dead-letter queue. pta-booking keeps what it could not send in an outbox and sends it again;
the consumers apply a message once however often it comes. NATS is lighter to run (one binary, no Erlang), and its
JetStream persistence gives what the events need. Its Quarkus extension (Quarkiverse
`quarkus-messaging-nats-jetstream`) is built on Quarkus 4, to which the services moved first.

## Decision

- **JetStream**, not core NATS: an event is a credit counted or a payment refunded, so it is stored and given to each
  consumer until acknowledged, including after the consumer was down.
- One **stream `PTA_BOOKING`**, subjects `pta.booking.>`, file storage, retention by limits (**14 days**), a
  **duplicate window of 2 minutes**. Each event goes on **`pta.booking.<type>`** (e.g. `pta.booking.SubscriptionCharged`)
  with **`Nats-Msg-Id`** = the event's id: an outbox resend within the window is stored once. The message body is
  unchanged (`BookingEventMessage`, with `tenant`).
- pta-booking publishes through its channel `booking-events` on the `quarkus-jetstream` connector, the subject and
  message id set per message (`PublishHeaders`); a publish completes once JetStream stored the message
  (`no-ack=false`), else the event goes to the outbox, as before.
- **The outbox comes first** (changed 2026-12-29, pta-booking 0.26.0). An event was sent after its session was saved, and
  went to the outbox only when the sending failed: pta-booking stopping in between lost it. Now a session's change and its
  events are saved in **one transaction** (`SessionRepository.save`, `saveAll` and `removeAll` with the events), both or
  neither; the events are then sent at once, and leave the outbox once JetStream stored them. Every 30 seconds the relay
  sends what is left, but for what is under 10 seconds old. An event may be sent twice, never none: past the duplicate
  window, the consumers' idempotence holds.
- Each consumer is a **durable pull consumer** with a filter: `pta-customer` on `pta.booking.SubscriptionCharged` and
  `pta.booking.SubscriptionCredited`, `pta-customer-news` on `pta.booking.ClientNews`, `pta-invoicing` on
  `pta.booking.PaidBookingCancelled`; `acknowledge-wait` 60 s,
  no `max-deliver`. The consumers keep their idempotence and their retries at once.
  A new subject gets a consumer of its own: the extension never changes one that exists.
- **Failures.** A failure that may pass (a database, Stripe) is nacked with a delay: JetStream gives the message
  again. One a retry cannot solve (no session left, unknown customer, pass or order) is logged with the
  event's id and acknowledged (the extension cannot terminate a message); it stays in `PTA_BOOKING` for its 14 days.
- **Never given up** (changed 2026-12-29, pta-customer 0.25.0 and pta-invoicing 0.20.0). `max-deliver` was 5: after some
  160 seconds of a database or Stripe away, a credit or a refund was lost. A message is now given again until it is applied,
  as long as the stream keeps it: after 30 s, 1, 5 and 15 minutes, then every hour. A refund does not wait for the message:
  it is saved with the order, and asked of Stripe by the retries of the orders. The extension declares a consumer when there
  is none and never changes it: each service lifts the limit of its own when it starts (`Redelivery`), its place in the
  stream kept.
- What was given up on before that is named by JetStream's advisory
  `$JS.EVENT.ADVISORY.CONSUMER.MAX_DELIVERIES.PTA_BOOKING.<consumer>`, kept 30 days in the stream **`PTA_DEAD`**: its
  stream sequence leads to the message (`nats stream get PTA_BOOKING <seq>`), to replay once the cause is fixed.
- The stream is **declared by the three services alike** (the first one up creates it; the same settings); `PTA_DEAD` by
  the two consumers. Production can create them beforehand with the same settings.
- **Configuration**: `PTA_NATS_URL` (`nats://host:4222`, or `tls://` for TLS), `PTA_NATS_USERNAME`,
  `PTA_NATS_PASSWORD`, in place of the `PTA_RABBITMQ_*` variables. In development NATS is a service of the
  Compose project the services share (`compose-devservices.yml`, Quarkus' Compose Dev Services, which configure the
  connection); in tests, the extension's Dev Service (the channels themselves on SmallRye's testing connector, but for a test per
  side on the real stream).

## Consequences

- Retention is by age, not by consumption: a consumer down for more than 14 days misses events (with RabbitMQ they
  waited in its queue). Production's monitoring watches the consumers' pending counts (`nats consumer info`).
- A dead letter is no longer a message in a queue but an advisory pointing to one: replaying means reading it from
  `PTA_BOOKING` by sequence and publishing it again (its `Nats-Msg-Id` is outside the duplicate window by then).
- The connector stops a consumer's subscription, and retries it, on a body it cannot read as JSON: only pta-booking
  publishes on `pta.booking.>`.
- **Cutover**: stop pta-booking (its events then wait in its outbox); let pta-customer and pta-invoicing empty their
  RabbitMQ queues, and look at the dead-letter queues; deploy NATS, then the three services with `PTA_NATS_URL`;
  pta-booking's outbox sends what was kept meanwhile. RabbitMQ is removed afterwards.
