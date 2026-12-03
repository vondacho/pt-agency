package ch.obya.pta.booking.domain.entity;

import java.time.Instant;

import ch.obya.pta.booking.domain.vo.BookingId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.experimental.Accessors;
import lombok.experimental.FieldDefaults;

/**
 * A participant's booking of a session. {@code bookedAt} is when the participant booked: the waiting list is served in
 * that order (first in, first out). It is paid with a session of a subscription, or by an online payment
 * ({@code payment}: pta-invoicing's order, then {@code subscription} is null). Once the session has started, the coach
 * tells whether the participant came ({@code attendance}; null until then).
 */
@Accessors(fluent = true)
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Booking {
    BookingId id;
    SubscriptionId subscription;
    Status status;
    Instant bookedAt;
    String payment;
    Attendance attendance;

    public enum Status {
        DONE, WAITING, PREBOOKED
    }

    /** Whether the participant came to the session. */
    public enum Attendance {
        ATTENDED, NO_SHOW
    }

    public static Booking of(BookingId id, SubscriptionId subscription, Status status) {
        return of(id, subscription, status, Instant.now());
    }

    public static Booking of(BookingId id, SubscriptionId subscription, Status status, Instant bookedAt) {
        return of(id, subscription, status, bookedAt, null);
    }

    public static Booking of(BookingId id, SubscriptionId subscription, Status status, Instant bookedAt, String payment) {
        return of(id, subscription, status, bookedAt, payment, null);
    }

    public static Booking of(BookingId id, SubscriptionId subscription, Status status, Instant bookedAt, String payment,
                             Attendance attendance) {
        return new Booking(id, subscription, status, bookedAt == null ? Instant.EPOCH : bookedAt, payment, attendance);
    }

    /** The same booking, the participant having come or not (null: not told yet). */
    public Booking attended(Attendance attendance) {
        return of(id, subscription, status, bookedAt, payment, attendance);
    }

    /** A seat paid online (pta-invoicing's order {@code payment}), not with a subscription. */
    public static Booking paid(SessionId session, ParticipantId participant, String payment) {
        return of(new BookingId(session, participant), null, Status.DONE, Instant.now(), payment);
    }

    public static Booking done(SessionId session, ParticipantId participant, SubscriptionId subscription) {
        return of(new BookingId(session, participant), subscription, Status.DONE);
    }

    /** The booked seat of a pre-booked or waiting booking; it keeps when it was booked. */
    public Booking confirmed() {
        return of(id, subscription, Status.DONE, bookedAt, payment, attendance);
    }

    /** A pre-booked seat for a booking leaving the waiting list; it keeps when it was booked. */
    public Booking prebooked() {
        return of(id, subscription, Status.PREBOOKED, bookedAt, payment, attendance);
    }

    public static Booking waiting(SessionId session, ParticipantId participant, SubscriptionId subscription) {
        return of(new BookingId(session, participant), subscription, Status.WAITING);
    }

    public static Booking prebooked(SessionId session, ParticipantId participant, SubscriptionId subscription) {
        return of(new BookingId(session, participant), subscription, Status.PREBOOKED);
    }
}
