package ch.obya.pta.booking.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;

import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.util.Samples;
import ch.obya.pta.booking.domain.vo.SubscriptionId;

/** Once a session has started, the coach tells who came: only those who had a seat. */
class AttendanceTest {

    private static String code(Throwable e) {
        return ((ch.obya.pta.common.domain.util.Problem.Exception) e).code();
    }

    @Test
    void who_came_is_told_once_the_session_has_started_and_can_be_changed() {
        var session = Samples.session(1, 5, Set.of());
        var participant = Samples.oneParticipant.get();
        session.book(participant, SubscriptionId.create());

        assertThatThrownBy(() -> session.recordAttendance(participant, Booking.Attendance.ATTENDED, session.startsAt().minusMinutes(1)))
                .satisfies(e -> assertThat(code(e)).isEqualTo("AttendanceTooEarly"));

        var recorded = session.recordAttendance(participant, Booking.Attendance.NO_SHOW, session.startsAt());
        assertThat(recorded.attendance()).isEqualTo(Booking.Attendance.NO_SHOW);
        // the booking stays what it was
        assertThat(recorded.status()).isEqualTo(Booking.Status.DONE);
        assertThat(recorded.bookedAt()).isEqualTo(session.findBooking(participant).orElseThrow().bookedAt());

        session.recordAttendance(participant, Booking.Attendance.ATTENDED, session.startsAt().plusHours(2));
        assertThat(session.findBooking(participant).orElseThrow().attendance()).isEqualTo(Booking.Attendance.ATTENDED);
        session.recordAttendance(participant, null, session.startsAt().plusHours(2));
        assertThat(session.findBooking(participant).orElseThrow().attendance()).isNull();
        assertThat(session.bookings()).hasSize(1);
    }

    @Test
    void only_a_participant_who_had_a_seat_is_told_about() {
        var session = Samples.session(1, 1, Set.of());
        var seated = Samples.oneParticipant.get();
        var waiting = Samples.oneParticipant.get();
        session.book(seated, SubscriptionId.create());
        assertThat(session.book(waiting, SubscriptionId.create()).status()).isEqualTo(Booking.Status.WAITING);

        assertThatThrownBy(() -> session.recordAttendance(waiting, Booking.Attendance.ATTENDED, session.startsAt()))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NotSeated"));
        assertThatThrownBy(() -> session.recordAttendance(Samples.oneParticipant.get(), Booking.Attendance.ATTENDED, session.startsAt()))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NoBooking"));
    }

    @Test
    void a_seat_given_from_the_waiting_list_keeps_what_was_told() {
        var booking = Booking.prebooked(Samples.session(1, 5, Set.of()).id(), Samples.oneParticipant.get(), SubscriptionId.create())
                .attended(Booking.Attendance.ATTENDED);
        assertThat(booking.confirmed().attendance()).isEqualTo(Booking.Attendance.ATTENDED);
    }
}
