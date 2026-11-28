package ch.obya.pta.booking.infrastructure.web;


import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;

/**
 * @param status   DONE (seat booked), PREBOOKED (seat held until the session's minimum is reached), WAITING (waiting list)
 * @param bookedAt when the participant booked: the waiting list is served in that order
 */
public record BookingDto(SessionId session, ParticipantId participant, Booking.Status status, java.time.Instant bookedAt) {

    public static BookingDto from(Booking booking) {
        return new BookingDto(booking.id().session(), booking.id().participant(), booking.status(), booking.bookedAt());
    }
}
