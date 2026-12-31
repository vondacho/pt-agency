package ch.obya.pta.customer.application;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.vo.CustomerId;

/** A client's bookings to come (pta-booking), when their account is closed. */
public interface ClientBookings {

    enum Return {PASS, PAYMENT, NOT_CHARGED, TOO_LATE}

    /**
     * A booking that closing the account cancels.
     *
     * @param subscription what paid, or was to pay, for it; null when paid online
     * @param given        what cancelling it gives back
     */
    record Booking(UUID article, UUID subscription, String title, LocalDateTime start, LocalDateTime stop, Return given) {
    }

    /**
     * Erases where they live and what was noted on their appointments, over or not. Fails with
     * {@code CustomerProblem.ServiceUnavailable}: to be asked again.
     */
    Uni<Void> forget(CustomerId client);

    /** Those to come, in chronological order. Fails with {@code CustomerProblem.ServiceUnavailable}. */
    Uni<List<Booking>> toCome(CustomerId client);

    /**
     * Cancels those made before {@code before}, and tells them; asked again, it finds none any more. Fails with
     * {@code CustomerProblem.ServiceUnavailable}: to be asked again.
     */
    Uni<List<Booking>> cancel(CustomerId client, Instant before);
}
