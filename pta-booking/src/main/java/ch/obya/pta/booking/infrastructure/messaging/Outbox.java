package ch.obya.pta.booking.infrastructure.messaging;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** The messages the broker did not take, kept to be sent again ({@link OutboxRelay}). */
public interface Outbox {

    /** Keeps the message (again: replaced). */
    Uni<Void> keep(BookingEventMessage message);

    /** The messages kept, in the order they were. */
    Uni<List<BookingEventMessage>> kept();

    /** The message was sent: no longer kept. */
    Uni<Void> sent(UUID message);
}
