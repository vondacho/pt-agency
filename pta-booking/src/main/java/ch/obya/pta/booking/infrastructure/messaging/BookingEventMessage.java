package ch.obya.pta.booking.infrastructure.messaging;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import ch.obya.pta.booking.domain.event.BookingCancelled;
import ch.obya.pta.booking.domain.event.ClientNews;
import ch.obya.pta.booking.domain.event.ParticipantWaitlisted;
import ch.obya.pta.booking.domain.event.SessionBooked;
import ch.obya.pta.booking.domain.event.SessionCreated;
import ch.obya.pta.booking.domain.event.SessionModified;
import ch.obya.pta.booking.domain.event.SessionPrebooked;
import ch.obya.pta.booking.domain.event.SessionRemoved;
import ch.obya.pta.booking.domain.event.SubscriptionCharged;
import ch.obya.pta.booking.domain.event.SubscriptionCredited;
import ch.obya.pta.common.domain.event.Event;

/**
 * A domain event of pta-booking, as published on the {@code pta.booking} exchange (routing key: {@code type}).
 * The contract with the other services: flat, ids as UUIDs, absent fields left out.
 *
 * @param id           this message's id: consumers may see a message more than once
 * @param type         the event, e.g. {@code SubscriptionCharged}
 * @param subscription for SubscriptionCharged and SubscriptionCredited: the subscription paying for the session
 * @param payment      for PaidBookingCancelled: pta-invoicing's order to refund
 * @param tenant       the business the event happened in (its slug): consumers act for it
 * @param news         for ClientNews: what a client is to be told by e-mail
 * @param word         for ClientNews: a few words of the business, if any
 * @param sessions     for ClientNews: the sessions it is about
 * @param byBusiness   for SubscriptionCredited: true when the business cancelled the session, not the client their booking
 */
public record BookingEventMessage(UUID id, String type, Instant occurredAt, UUID session, UUID participant,
                                  UUID subscription, String payment, String tenant, Boolean byBusiness,
                                  ClientNews.Kind news, String word, List<Told> sessions) {

    /** A session as a client is told of it: when and where, local time; {@code before} for one moved; {@code paid} for one cancelled; {@code coach} for a personal training someone else leads now. */
    public record Told(UUID id, UUID article, String title, LocalDateTime start, LocalDateTime stop, String place, String address,
                       ClientNews.Moment before, ClientNews.Status status, ClientNews.Paid paid, UUID subscription, String coach) {

        static Told of(ClientNews.Item s) {
            return new Told(s.session().id(), s.article().id(), s.title(), s.now().start(), s.now().stop(), s.now().place(), s.now().address(),
                    s.before(), s.status(), s.paid(), s.subscription() == null ? null : s.subscription().id(), s.coach());
        }
    }

    public BookingEventMessage(UUID id, String type, Instant occurredAt, UUID session, UUID participant, UUID subscription) {
        this(id, type, occurredAt, session, participant, subscription, null, null, null, null, null, null);
    }

    public BookingEventMessage(UUID id, String type, Instant occurredAt, UUID session, UUID participant, UUID subscription,
                               String payment) {
        this(id, type, occurredAt, session, participant, subscription, payment, null, null, null, null, null);
    }

    /** This message, in {@code tenant}'s business. */
    public BookingEventMessage in(String tenant) {
        return new BookingEventMessage(id, type, occurredAt, session, participant, subscription, payment, tenant, byBusiness, news, word, sessions);
    }

    /** The messages of what happened in {@code tenant}'s business, in that order; none for an event not published. */
    public static List<BookingEventMessage> of(Collection<Event> events, String tenant) {
        return events.stream().map(BookingEventMessage::of).filter(Objects::nonNull).map(m -> m.in(tenant)).toList();
    }

    /** The message of a domain event; null for an event not published. */
    public static BookingEventMessage of(Event event) {
        var id = UUID.randomUUID();
        return switch (event) {
            case SubscriptionCharged e -> new BookingEventMessage(id, "SubscriptionCharged", e.timestamp(), e.session().id(),
                    e.participant().id(), e.subscription().id());
            case SubscriptionCredited e -> new BookingEventMessage(id, "SubscriptionCredited", e.timestamp(), e.session().id(),
                    e.participant().id(), e.subscription().id(), null, null, e.byBusiness() ? true : null, null, null, null);
            case ch.obya.pta.booking.domain.event.PaidBookingCancelled e -> new BookingEventMessage(id, "PaidBookingCancelled",
                    e.timestamp(), e.session().id(), e.participant().id(), null, e.payment());
            case SessionBooked e -> new BookingEventMessage(id, "SessionBooked", e.timestamp(), e.session().id(), e.participant().id(), null);
            case SessionPrebooked e -> new BookingEventMessage(id, "SessionPrebooked", e.timestamp(), e.session().id(), e.participant().id(), null);
            case ParticipantWaitlisted e -> new BookingEventMessage(id, "ParticipantWaitlisted", e.timestamp(), e.session().id(), e.participant().id(), null);
            case BookingCancelled e -> new BookingEventMessage(id, "BookingCancelled", e.timestamp(), e.session().id(), e.participant().id(), null);
            case SessionCreated e -> new BookingEventMessage(id, "SessionCreated", e.timestamp(), e.id().id(), null, null);
            case SessionModified e -> new BookingEventMessage(id, "SessionModified", e.timestamp(), e.id().id(), null, null);
            case SessionRemoved e -> new BookingEventMessage(id, "SessionRemoved", e.timestamp(), e.id().id(), null, null);
            case ClientNews e -> new BookingEventMessage(id, "ClientNews", e.timestamp(), null, e.participant().id(), null, null, null, null,
                    e.kind(), e.word(), e.sessions().stream().map(Told::of).toList());
            default -> null;
        };
    }
}
