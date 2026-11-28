package ch.obya.pta.booking.domain;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.event.SessionBooked;
import ch.obya.pta.booking.domain.util.Samples;
import ch.obya.pta.booking.domain.vo.BookingId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.common.domain.vo.Quota;

import static ch.obya.pta.booking.domain.entity.Booking.Status.DONE;
import static ch.obya.pta.booking.domain.entity.Booking.Status.PREBOOKED;
import static ch.obya.pta.booking.domain.entity.Booking.Status.WAITING;
import static org.assertj.core.api.Assertions.assertThat;

/** The waiting list is served first in, first out, when seats are freed by a cancellation or a higher maximum. */
class WaitingListTest {

    static final Instant T0 = Instant.parse("2026-11-01T08:00:00Z");

    final ParticipantId seated1 = Samples.oneParticipant.get();
    final ParticipantId seated2 = Samples.oneParticipant.get();
    final ParticipantId first = Samples.oneParticipant.get();
    final ParticipantId second = Samples.oneParticipant.get();
    final ParticipantId third = Samples.oneParticipant.get();

    /** A full session (two seats) and three participants waiting, stored out of their booking order. */
    private Session fullSession(int min, int max) {
        var template = Samples.session(min, max, java.util.Set.of());
        var bookings = new LinkedHashSet<Booking>();
        bookings.add(booking(template, seated1, DONE, 0));
        bookings.add(booking(template, seated2, DONE, 1));
        bookings.add(booking(template, third, WAITING, 40));
        bookings.add(booking(template, first, WAITING, 20));
        bookings.add(booking(template, second, WAITING, 30));
        return new Session(template.id(), template.articleId(), "test", template.state().slot(), template.state().location(),
                new Quota(min, max), bookings);
    }

    private static Booking booking(Session session, ParticipantId participant, Booking.Status status, int minute) {
        return Booking.of(new BookingId(session.id(), participant), Samples.oneYearlySubscription.get().id(), status,
                T0.plusSeconds(60L * minute));
    }

    private static Map<ParticipantId, Booking.Status> statuses(Session session) {
        return session.bookings().stream().collect(Collectors.toMap(b -> b.id().participant(), Booking::status));
    }

    @Test
    void the_waiting_list_is_in_booking_order() {
        assertThat(fullSession(1, 2).waitingList()).extracting(b -> b.id().participant()).containsExactly(first, second, third);
    }

    @Test
    void a_higher_maximum_seats_the_first_waiting_participants() {
        var session = fullSession(1, 2);
        session.domainEvents();

        session.modify().resize(new Quota(1, 4)).done();

        var statuses = statuses(session);
        assertThat(statuses.get(first)).isEqualTo(DONE);
        assertThat(statuses.get(second)).isEqualTo(DONE);
        assertThat(statuses.get(third)).isEqualTo(WAITING);
        assertThat(session.waitingList()).extracting(b -> b.id().participant()).containsExactly(third);
        assertThat(session.domainEvents()).filteredOn(SessionBooked.class::isInstance)
                .extracting(e -> ((SessionBooked) e).participant()).containsExactly(first, second);
        // a seat keeps when it was booked
        assertThat(session.findBooking(first).orElseThrow().bookedAt()).isEqualTo(T0.plusSeconds(60L * 20));
    }

    @Test
    void an_unlimited_session_seats_the_whole_waiting_list() {
        var session = fullSession(1, 2);
        session.modify().resize(new Quota(1, null)).done();
        assertThat(session.waitingList()).isEmpty();
        assertThat(statuses(session).values()).containsOnly(DONE);
    }

    @Test
    void the_same_maximum_seats_nobody() {
        var session = fullSession(1, 2);
        session.modify().rename("renamed").done();
        assertThat(session.waitingList()).hasSize(3);
    }

    @Test
    void a_cancelled_seat_goes_to_the_first_waiting_participant() {
        var session = fullSession(1, 2);
        session.cancel(seated1);
        var statuses = statuses(session);
        assertThat(statuses.get(first)).isEqualTo(DONE);
        assertThat(statuses.get(second)).isEqualTo(WAITING);
        assertThat(statuses.get(third)).isEqualTo(WAITING);
    }

    @Test
    void below_the_minimum_the_seats_given_are_pre_booked_until_it_is_reached() {
        var session = fullSession(2, 2);

        // minimum 6, maximum 6: four seats for the three waiting, five seated, still below the minimum
        session.modify().resize(new Quota(6, 6)).done();

        var statuses = statuses(session);
        assertThat(statuses.get(seated1)).isEqualTo(DONE);
        assertThat(List.of(statuses.get(first), statuses.get(second), statuses.get(third))).containsOnly(PREBOOKED);

        // a lower minimum, now reached: the pre-booked seats are booked
        session.modify().resize(new Quota(5, 6)).done();
        assertThat(statuses(session).values()).containsOnly(DONE);
    }

    @Test
    void a_lower_minimum_confirms_the_pre_booked_seats_once_reached() {
        var session = Samples.session(3, 10, java.util.Set.of());
        var a = Samples.oneParticipant.get();
        var b = Samples.oneParticipant.get();
        session.book(a, Samples.oneYearlySubscription.get().id());
        session.book(b, Samples.oneYearlySubscription.get().id());
        assertThat(statuses(session).values()).containsOnly(PREBOOKED);

        session.modify().resize(new Quota(2, 10)).done();

        assertThat(statuses(session).values()).containsOnly(DONE);
        Function<ParticipantId, Booking.Status> status = p -> statuses(session).get(p);
        assertThat(status.apply(a)).isEqualTo(DONE);
    }
}
