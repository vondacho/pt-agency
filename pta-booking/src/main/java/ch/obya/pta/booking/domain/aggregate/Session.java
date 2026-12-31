package ch.obya.pta.booking.domain.aggregate;


import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.event.*;
import ch.obya.pta.booking.domain.vo.*;
import ch.obya.pta.common.domain.entity.BaseEntity;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.util.CommonProblem;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.Accessors;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static ch.obya.pta.booking.domain.entity.Booking.Status.WAITING;
import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

@Accessors(chain = true, fluent = true)
@Getter
public class Session extends BaseEntity<Session, SessionId, Session.State> {

    private final ArticleId articleId;
    /** Set when the session is an appointment booked in a free slot of the coach; absent for scheduled sessions. */
    private final ch.obya.pta.booking.domain.vo.Appointment appointment;
    @lombok.Builder(builderClassName = "Builder", toBuilder = true, access = AccessLevel.PRIVATE)
    public record State(
        String title,
        TimeSlot slot,
        Location location,
        Quota quota,
        Set<Booking> bookings,
        /* optional: who leads the session, where it takes place, a note for this session */
        InstructorId instructor,
        VenueId venue,
        String note,
        /* the series it was scheduled with, one session per date; absent for a session scheduled alone */
        ch.obya.pta.booking.domain.vo.SeriesId series) {
        public State {
            ifNullThrow(title, CommonProblem.AttributeNotNull.toException("Session.title"));
            ifNullThrow(slot, CommonProblem.AttributeNotNull.toException("Session.slot"));
            ifNullThrow(location, CommonProblem.AttributeNotNull.toException("Session.location"));
            ifNullThrow(quota, CommonProblem.AttributeNotNull.toException("Session.quota"));
        }
    }

    @lombok.Builder(builderClassName = "Builder", toBuilder = true)
    public record TimeSlot(LocalDate dow, LocalTime start, LocalTime stop, Duration duration) {
        public TimeSlot {
            ifNullThrow(start, CommonProblem.AttributeNotNull.toException("TimeSlot.start"));
            ifNullThrow(stop, CommonProblem.AttributeNotNull.toException("TimeSlot.stop"));
            ifNullThrow(duration, CommonProblem.AttributeNotNull.toException("TimeSlot.duration"));
            ifThrow(() -> start.isAfter(stop), BookingProblem.TimeSlotInvalid.toException(dow, start, stop, duration));
        }
    }

    public Session(SessionId id, ArticleId articleId, String title, TimeSlot slot, Location location, Quota quota, Set<Booking> bookings) {
        this(id, articleId, title, slot, location, quota, bookings, null, null, null);
    }

    /** A session as it was saved (rehydration): no rule runs, the values are taken as they are. */
    public Session(SessionId id, ArticleId articleId, String title, TimeSlot slot, Location location, Quota quota, Set<Booking> bookings,
                   InstructorId instructor, VenueId venue, String note) {
        this(id, articleId, title, slot, location, quota, bookings, instructor, venue, note, null);
    }

    /** A session as it was saved, with its appointment if it is one (rehydration). */
    public Session(SessionId id, ArticleId articleId, String title, TimeSlot slot, Location location, Quota quota, Set<Booking> bookings,
                   InstructorId instructor, VenueId venue, String note, ch.obya.pta.booking.domain.vo.Appointment appointment) {
        super(id, new State(title, slot, location, quota, new LinkedHashSet<>(bookings), instructor, venue, note, null));
        ifNullThrow(articleId, CommonProblem.AttributeNotNull.toException("Session.articleId"));
        this.articleId = articleId;
        this.appointment = appointment;
    }

    /** A new appointment, booked in a free slot of the instructor. */
    public static Session appointment(ArticleId articleId, String title, TimeSlot slot, Location location,
                                      InstructorId instructor, VenueId venue, ch.obya.pta.booking.domain.vo.Appointment appointment) {
        return new Session(SessionId.create(), articleId, title, slot, location, new Quota(1, 1), new HashSet<>(),
                instructor, venue, null, appointment);
    }

    /** Makes it one of a series (null: alone). */
    public Session inSeries(ch.obya.pta.booking.domain.vo.SeriesId series) {
        state = state.toBuilder().series(series).build();
        return this;
    }

    /** What a session is planned with: what staff may change, all at once. */
    public record Plan(String title, TimeSlot slot, Location location, Quota quota, InstructorId instructor, VenueId venue, String note) {
    }

    public Plan plan() {
        return new Plan(state.title(), state.slot(), state.location(), state.quota(), state.instructor(), state.venue(), state.note());
    }

    /**
     * Makes the change made to another session of its series ({@code before} → {@code after}): only what changed there
     * changes here, so what was arranged for this date alone stays. A change of day moves it by as many days.
     */
    public void follow(Plan before, Plan after) {
        var changes = modify();
        if (!Objects.equals(before.title(), after.title())) changes.rename(after.title());
        if (!Objects.equals(before.location(), after.location())) changes.relocate(after.location());
        if (!Objects.equals(before.quota(), after.quota())) changes.resize(after.quota());
        // another instructor arranged for this date stays
        if (!Objects.equals(before.instructor(), after.instructor()) && Objects.equals(before.instructor(), state.instructor()))
            changes.assign(after.instructor());
        if (!Objects.equals(before.venue(), after.venue())) changes.host(after.venue());
        if (!Objects.equals(before.note(), after.note())) changes.annotate(after.note());
        var from = before.slot();
        var to = after.slot();
        if (!from.equals(to)) {
            var sameTimes = from.start().equals(to.start()) && from.stop().equals(to.stop());
            var times = sameTimes ? state.slot() : to;
            changes.reschedule(new TimeSlot(state.slot().dow().plusDays(ChronoUnit.DAYS.between(from.dow(), to.dow())),
                    times.start(), times.stop(), times.duration()));
        }
        changes.done();
    }

    /** Whether both take some of the same time. */
    public boolean overlaps(Session other) {
        var mine = state.slot();
        var theirs = other.state().slot();
        return mine.dow().equals(theirs.dow()) && mine.start().isBefore(theirs.stop()) && theirs.start().isBefore(mine.stop());
    }

    /** A hold whose time is over and that nobody booked: its slot is free again. */
    public boolean isExpiredHold(java.time.Instant now) {
        return isAppointment() && appointment.isHold() && bookings().isEmpty()
                && appointment.heldUntil() != null && appointment.heldUntil().isBefore(now);
    }

    /** A slot kept for a client who has not paid yet: neither booked, nor to be changed by anyone else. */
    public boolean isBeingPaid() {
        return isAppointment() && appointment.isHold() && bookings().isEmpty();
    }

    /** Whose appointment it is: who booked it, or is paying for it; none for a class. */
    public Optional<ParticipantId> client() {
        return isAppointment() ? bookings().stream().findFirst().map(b -> b.id().participant()).or(() -> Optional.ofNullable(appointment.heldFor()))
                : Optional.empty();
    }

    /** Of an appointment at the client's home: its postcode, the end of its address (see AppointmentService); null otherwise. */
    public String homePostcode() {
        if (!isAppointment() || appointment.format() != Format.HOME) return null;
        var place = state.location().name();
        return place.substring(place.lastIndexOf(',') + 1).strip();
    }

    public boolean isAppointment() {
        return appointment != null;
    }

    public Session(ArticleId articleId, String title, TimeSlot slot, Location location, Quota quota) {
        this(SessionId.create(), articleId, title, slot, location, quota, new HashSet<>());
    }

    @Override
    protected State cloneState() {
        return state.toBuilder().build();
    }

    @Override
    public State validate(State state) {
        return state;
    }

    public Set<Booking> bookings() {
        return Set.copyOf(state.bookings);
    }

    /**
     * Books a seat for the participant: confirmed once the session's minimum is reached (the booking that reaches it
     * confirms the pre-booked ones), pre-booked below it, on the waiting list when no seat is left.
     * Booking again leaves an existing booking unchanged.
     */
    public Booking book(ParticipantId participant, SubscriptionId subscription) {
        var existingBooking = findBooking(participant);
        if (existingBooking.isPresent()) {
            return existingBooking.get();
        }

        // participants on the waiting list hold no seat
        var seated = (int) state.bookings.stream().filter(b -> b.status() != WAITING).count();

        Booking booking;
        if (state.quota.inQuota(seated)) {
            if (state.quota.moreThanMaxQuota(seated + 1)) {
                booking = Booking.waiting(id, participant, subscription);
                andEvent(new ParticipantWaitlisted(this.id, participant));
            } else {
                booking = Booking.done(id, participant, subscription);
                andEvent(new SessionBooked(this.id, participant),
                        new SubscriptionCharged(this.id, subscription, participant));
            }
        } else if (state.quota.inQuota(seated + 1)) {
            var confirmedBookings = state.bookings.stream().map(Booking::confirmed).toList();
            state.bookings.clear();
            state.bookings.addAll(confirmedBookings);
            booking = Booking.done(id, participant, subscription);
            confirmedBookings.forEach(it ->
                    andEvent(new SessionBooked(this.id, it.id().participant()),
                            new SubscriptionCharged(this.id, it.subscription(), it.id().participant()))
            );
            andEvent(new SessionBooked(this.id, participant),
                    new SubscriptionCharged(this.id, subscription, participant));
        } else {
            booking = Booking.prebooked(id, participant, subscription);
            andEvent(new SessionPrebooked(this.id, participant));
        }
        state.bookings.add(booking);
        return booking;
    }

    /**
     * Books the appointment's seat for the participant who paid for it online (pta-invoicing's order
     * {@code payment}); paying again for it changes nothing.
     */
    public Booking bookPaid(ParticipantId participant, String payment) {
        var existing = findBooking(participant);
        if (existing.isPresent()) return existing.get();
        var booking = Booking.paid(id, participant, payment);
        state.bookings.add(booking);
        andEvent(new SessionBooked(this.id, participant));
        return booking;
    }

    /** When the session starts. */
    public LocalDateTime startsAt() {
        return LocalDateTime.of(state.slot.dow(), state.slot.start());
    }

    /**
     * Until when a booked seat can be cancelled, given the course's deadline in hours; absent when there is none.
     */
    public Optional<LocalDateTime> cancellableUntil(Integer cancellationHours) {
        return Optional.ofNullable(cancellationHours).map(hours -> startsAt().minusHours(hours));
    }

    public void cancel(ParticipantId participant) {
        cancel(participant, null, null);
    }

    /**
     * Cancels the participant's booking. A booked seat can only be cancelled until the course's deadline
     * ({@code cancellationHours} before the start); leaving the waiting list or a pre-booking is always possible,
     * the session not being confirmed for the participant yet.
     */
    public void cancel(ParticipantId participant, LocalDateTime now, Integer cancellationHours) {
        var booking = findBooking(participant);
        ifThrow(booking::isEmpty, BookingProblem.NoBooking.toException(this.id, participant));
        ifThrow(() -> booking.get().status() == Booking.Status.DONE && now != null
                        && cancellableUntil(cancellationHours).map(deadline -> !now.isBefore(deadline)).orElse(false),
                BookingProblem.CancellationClosed.toException(this.id, cancellationHours));

        giveBack(booking.get(), false);

        // only a cancelled seat can go to the waiting list; leaving the waiting list frees none
        if (booking.get().status() != WAITING) {
            seatWaitingParticipants();
        }
    }

    /** What leaving gives back to the participant: their session on their pass, their payment, nothing as nothing was charged, or nothing as it is too late. */
    public enum Return {
        PASS, PAYMENT, NOT_CHARGED, TOO_LATE
    }

    /** What {@link #leave} would give back now for the booking. */
    public Return returnOf(Booking booking, LocalDateTime now, Integer cancellationHours) {
        if (booking.status() != Booking.Status.DONE) return Return.NOT_CHARGED;
        if (cancellableUntil(cancellationHours).map(deadline -> !now.isBefore(deadline)).orElse(false)) return Return.TOO_LATE;
        return booking.payment() != null ? Return.PAYMENT : Return.PASS;
    }

    /**
     * Takes the participant out of the session, their account being closed: as {@link #cancel} until the course's
     * deadline. After it, their seat is free all the same, but nothing is given back; nor is anyone seated from the
     * waiting list, who could no longer cancel themselves.
     */
    public Return leave(ParticipantId participant, LocalDateTime now, Integer cancellationHours) {
        var booking = findBooking(participant).orElseThrow(BookingProblem.NoBooking.toException(this.id, participant));
        var given = returnOf(booking, now, cancellationHours);
        if (given == Return.TOO_LATE) {
            state.bookings.removeIf(b -> b.id().equals(booking.id()));
            andEvent(new BookingCancelled(this.id, participant));
        } else {
            cancel(participant, now, cancellationHours);
        }
        return given;
    }

    /**
     * Cancels every booking, the business cancelling the session: whatever the course's deadline, and without seating
     * anyone from the waiting list. Whoever came keeps their booking: they had their session.
     */
    public void cancelAll() {
        state.bookings.stream().filter(b -> b.attendance() != Booking.Attendance.ATTENDED).toList()
                .forEach(b -> giveBack(b, true));
    }

    /** Takes the booking away and gives back what paid for it: the subscription's session, or the online payment (refunded). */
    private void giveBack(Booking booking, boolean byBusiness) {
        var participant = booking.id().participant();
        state.bookings.removeIf(b -> b.id().equals(booking.id()));
        andEvent(new BookingCancelled(this.id, participant));
        if (booking.subscription() != null) {
            andEvent(new SubscriptionCredited(this.id, booking.subscription(), participant,
                    // who was only waiting loses no seat
                    byBusiness && booking.status() != WAITING));
        } else if (booking.payment() != null) {
            andEvent(new ch.obya.pta.booking.domain.event.PaidBookingCancelled(this.id, participant, booking.payment()));
        }
    }

    /** The participants on the waiting list, first in first. */
    public java.util.List<Booking> waitingList() {
        return state.bookings.stream().filter(b -> b.status() == WAITING)
                .sorted(Comparator.comparing(Booking::bookedAt))
                .toList();
    }

    private int seated() {
        return (int) state.bookings.stream().filter(b -> b.status() != WAITING).count();
    }

    private boolean minimumReached(int seated) {
        return state.quota.min() == null || seated >= state.quota.min();
    }

    /**
     * Gives the free seats to the waiting list, first in first out: a seat is booked once the session's minimum is
     * reached, pre-booked below it. Then, if the minimum is reached, the pre-booked seats are booked.
     */
    private void seatWaitingParticipants() {
        for (var waiting : waitingList()) {
            var seated = seated();
            if (state.quota.moreThanMaxQuota(seated + 1)) break;
            var participant = waiting.id().participant();
            state.bookings.removeIf(b -> b.id().equals(waiting.id()));
            if (minimumReached(seated + 1)) {
                state.bookings.add(waiting.confirmed());
                andEvent(new SessionBooked(this.id, participant), new SubscriptionCharged(this.id, waiting.subscription(), participant));
            } else {
                state.bookings.add(waiting.prebooked());
                andEvent(new SessionPrebooked(this.id, participant));
            }
        }
        if (minimumReached(seated())) {
            state.bookings.stream().filter(b -> b.status() == Booking.Status.PREBOOKED).toList().forEach(prebooked -> {
                state.bookings.removeIf(b -> b.id().equals(prebooked.id()));
                state.bookings.add(prebooked.confirmed());
                andEvent(new SessionBooked(this.id, prebooked.id().participant()),
                        new SubscriptionCharged(this.id, prebooked.subscription(), prebooked.id().participant()));
            });
        }
    }

    /**
     * Tells whether the participant came ({@code null}: not told), once the session has started ({@code now}, local
     * time); only a participant who had a seat, not one on the waiting list.
     */
    public Booking recordAttendance(ParticipantId participant, Booking.Attendance attendance, LocalDateTime now) {
        var booking = findBooking(participant);
        ifThrow(booking::isEmpty, BookingProblem.NoBooking.toException(this.id, participant));
        ifThrow(() -> booking.get().status() == WAITING, BookingProblem.NotSeated.toException(participant.id(), this.id.id()));
        ifThrow(() -> now.isBefore(startsAt()), BookingProblem.AttendanceTooEarly.toException(this.id.id()));
        var recorded = booking.get().attended(attendance);
        state.bookings.removeIf(b -> b.id().equals(recorded.id()));
        state.bookings.add(recorded);
        return recorded;
    }

    public Optional<Booking> findBooking(ParticipantId participant) {
        return state.bookings.stream().filter(it -> it.id().equals(this.id, participant)).findFirst();
    }

    /** Where an appointment was, once its client is to be forgotten and it was at their home. */
    private static final Location SOMEONES_HOME = new Location("–");

    /** Of an appointment: where its client lives, and what was noted, are no longer known; whether that changes it. */
    public boolean anonymous() {
        if (appointment == null) return false;
        var place = appointment.format() == ch.obya.pta.booking.domain.vo.Format.HOME ? SOMEONES_HOME : state.location();
        if (state.note() == null && place.equals(state.location())) return false;
        state = state.toBuilder().location(place).note(null).build();
        return true;
    }

    public Session.Modifier modify() {
        return this.new Modifier();
    }

    /** Of an appointment, its title, place and single seat are what the client booked: they stay, whatever is asked. */
    public class Modifier {
        private final State.Builder stateBuilder = state.toBuilder();

        public Modifier rename(String title) {
            if (!isAppointment()) stateBuilder.title(title);
            return this;
        }

        public Modifier relocate(Location location) {
            if (!isAppointment()) stateBuilder.location(location);
            return this;
        }

        public Modifier reschedule(TimeSlot slot) {
            stateBuilder.slot(slot);
            return this;
        }

        public Modifier assign(InstructorId instructor) {
            stateBuilder.instructor(instructor);
            return this;
        }

        public Modifier host(VenueId venue) {
            if (!isAppointment()) stateBuilder.venue(venue);
            return this;
        }

        public Modifier annotate(String note) {
            stateBuilder.note(note);
            return this;
        }

        public Modifier resize(Quota quota) {
            if (!isAppointment()) stateBuilder.quota(quota);
            return this;
        }

        /**
         * Applies the changes. The quota cannot go below the seats already booked; seats it frees (a higher maximum)
         * go to the waiting list, first in first out, and a lower minimum confirms the pre-booked seats once reached.
         */
        public void done() {
            var changed = stateBuilder.build();
            var booked = (int) changed.bookings().stream().filter(b -> b.status() != WAITING).count();
            ifThrow(() -> changed.quota().moreThanMaxQuota(booked),
                    BookingProblem.QuotaBelowBookings.toException(id.id(), booked, changed.quota().max()));
            state = changed;
            seatWaitingParticipants();
        }
    }

}
