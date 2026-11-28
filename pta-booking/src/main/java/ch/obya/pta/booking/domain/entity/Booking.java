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
 * that order (first in, first out).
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

    public enum Status {
        DONE, WAITING, PREBOOKED
    }

    public static Booking of(BookingId id, SubscriptionId subscription, Status status) {
        return of(id, subscription, status, Instant.now());
    }

    public static Booking of(BookingId id, SubscriptionId subscription, Status status, Instant bookedAt) {
        return new Booking(id, subscription, status, bookedAt == null ? Instant.EPOCH : bookedAt);
    }

    public static Booking done(SessionId session, ParticipantId participant, SubscriptionId subscription) {
        return of(new BookingId(session, participant), subscription, Status.DONE);
    }

    /** The booked seat of a pre-booked or waiting booking; it keeps when it was booked. */
    public Booking confirmed() {
        return of(id, subscription, Status.DONE, bookedAt);
    }

    /** A pre-booked seat for a booking leaving the waiting list; it keeps when it was booked. */
    public Booking prebooked() {
        return of(id, subscription, Status.PREBOOKED, bookedAt);
    }

    public static Booking waiting(SessionId session, ParticipantId participant, SubscriptionId subscription) {
        return of(new BookingId(session, participant), subscription, Status.WAITING);
    }

    public static Booking prebooked(SessionId session, ParticipantId participant, SubscriptionId subscription) {
        return of(new BookingId(session, participant), subscription, Status.PREBOOKED);
    }
}
