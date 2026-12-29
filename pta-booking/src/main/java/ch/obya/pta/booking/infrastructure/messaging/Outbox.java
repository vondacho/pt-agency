package ch.obya.pta.booking.infrastructure.messaging;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** The messages to send, saved with the change they tell and kept until the broker took them ({@link OutboxRelay}). */
public interface Outbox {

    /** Keeps the message (again: replaced). */
    Uni<Void> keep(BookingEventMessage message);

    /** The messages kept for {@code atLeast}, in the order they were; one that cannot be read is left out, and stays. */
    Uni<List<BookingEventMessage>> kept(Duration atLeast);

    /** All the messages kept. */
    default Uni<List<BookingEventMessage>> kept() {
        return kept(Duration.ZERO);
    }

    /** The message was sent: no longer kept. */
    Uni<Void> sent(UUID message);
}
