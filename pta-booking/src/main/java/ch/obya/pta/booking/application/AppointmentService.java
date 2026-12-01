package ch.obya.pta.booking.application;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.ArticleStore.AppointmentTerms;
import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.event.SessionCreated;
import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.Appointment;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Location;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.VenueId;
import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.common.domain.event.Event;

/**
 * Appointments: a client books a service (personal training) in a free slot of a coach, at home, remotely or in a gym.
 * The appointment is a session of its own (one booking, for the client and their companions), so everything that
 * works for sessions works for it: the credit of a subscription, the cancellation deadline, the client's bookings.
 */
@ApplicationScoped
public class AppointmentService {

    /** Slots are offered at most this many days at once. */
    public static final int MAX_DAYS = 31;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] ROOM = "abcdefghijkmnpqrstuvwxyz23456789".toCharArray();

    /**
     * A client's appointment request.
     *
     * @param people   the client and their companions, 1 to the service's maximum
     * @param address  for a home session: the street and town
     * @param postcode for a home session: checked against the coach's home areas
     * @param venue    for a gym session: the gym
     */
    public record Request(ArticleId article, Format format, LocalDateTime start, ParticipantId participant, int people,
                          String address, String postcode, VenueId venue) {
    }

    @Inject
    ArticleStore articles;

    @Inject
    AvailabilityRepository availabilities;

    @Inject
    SessionRepository sessions;

    @Inject
    VenueRepository venues;

    @Inject
    AgendaLock agenda;

    @Inject
    BookingService bookings;

    @Inject
    EventPublisher events;

    /** The video room of a remote appointment: this base and a random, unguessable name. */
    @ConfigProperty(name = "pta.appointments.meeting-url-base", defaultValue = "https://meet.jit.si/pta-")
    String meetingUrlBase;

    /** An instructor's availability; a null item when they take no appointment. */
    public Uni<Availability> availabilityOf(InstructorId instructor) {
        return availabilities.findOne(instructor);
    }

    public Uni<Availability> define(Availability availability) {
        return availabilities.save(availability);
    }

    /**
     * The free slots for the service in the format between the days, across the coaches; for a home session at a
     * postcode, only the coaches visiting it.
     */
    public Uni<List<Availability.Slot>> slots(ArticleId article, Format format, LocalDate from, LocalDate to, String postcode) {
        var last = to.isAfter(from.plusDays(MAX_DAYS)) ? from.plusDays(MAX_DAYS) : to;
        return termsOf(article, format, 1)
                .flatMap(terms -> availabilities.findAll()
                        .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                        .filter(a -> format != Format.HOME || postcode == null || a.visits(postcode))
                        .onItem().transformToUniAndConcatenate(a -> busyOf(a.instructor(), from, last)
                                .map(busy -> a.freeSlots(from, last, terms.duration(), format, busy, LocalDateTime.now())))
                        .collect().asList())
                .map(AppointmentService::merge);
    }

    /**
     * Books the appointment: the slot must still be free for a coach (and, at home, in their area), and the client
     * must hold a subscription giving access to the service (its credit is used). Two clients booking the same slot:
     * the second one gets {@code SlotNotFree}.
     */
    public Uni<Session> book(Request request) {
        var day = request.start().toLocalDate();
        return termsOf(request.article(), request.format(), request.people())
                .flatMap(terms -> placeOf(request)
                        .flatMap(place -> bookings.subscriptionFor(request.article(), day, request.participant(), "appointment")
                                .flatMap(subscription -> chooseInstructor(request, terms)
                                        .call(chosen -> agenda.claim(chosen.instructor(), day, chosen.version()))
                                        .map(chosen -> appointment(request, terms, place, chosen.instructor(), subscription)))))
                .call(sessions::save)
                .call(session -> {
                    var all = new ArrayList<Event>();
                    all.add(new SessionCreated(session.id()));
                    all.addAll(session.domainEvents());
                    return events.publish(all);
                });
    }

    /** The new appointment, booked for the client with their subscription. */
    private Session appointment(Request request, AppointmentTerms terms, Place place, InstructorId instructor,
                                ch.obya.pta.booking.domain.vo.SubscriptionId subscription) {
        var start = request.start();
        var end = start.plus(terms.duration());
        var session = Session.appointment(request.article(), terms.title(),
                new Session.TimeSlot(start.toLocalDate(), start.toLocalTime(), end.toLocalTime(), terms.duration()),
                new Location(place.name()), instructor, place.venue(),
                new Appointment(request.format(), request.people(),
                        request.format() == Format.REMOTE ? meetingUrlBase + room() : null));
        session.book(request.participant(), subscription);
        return session;
    }

    /** How long a slot is kept for a client paying for it (Stripe's checkout lasts 30 minutes at least). */
    public static final java.time.Duration HOLD = java.time.Duration.ofMinutes(35);

    /**
     * Keeps the slot for the client while they pay for the session: the same checks as {@link #book}, without a
     * subscription. The hold is booked by {@link #confirm} once paid, or set free when its time is over.
     */
    public Uni<Session> hold(Request request) {
        var day = request.start().toLocalDate();
        return termsOf(request.article(), request.format(), request.people())
                .flatMap(terms -> placeOf(request)
                        .flatMap(place -> chooseInstructor(request, terms)
                                .call(chosen -> agenda.claim(chosen.instructor(), day, chosen.version()))
                                .map(chosen -> {
                                    var start = request.start();
                                    var end = start.plus(terms.duration());
                                    return Session.appointment(request.article(), terms.title(),
                                            new Session.TimeSlot(day, start.toLocalTime(), end.toLocalTime(), terms.duration()),
                                            new Location(place.name()), chosen.instructor(), place.venue(),
                                            new Appointment(request.format(), request.people(),
                                                    request.format() == Format.REMOTE ? meetingUrlBase + room() : null,
                                                    request.participant(), java.time.Instant.now().plus(HOLD)));
                                })))
                .call(sessions::save)
                .call(session -> events.publish(List.of(new SessionCreated(session.id()))));
    }

    /**
     * Books the held slot for its client, paid online ({@code payment}: pta-invoicing's order). Idempotent. A hold whose
     * time is over is still booked if its slot is still free; otherwise {@code SlotNotFree} (the payment is refunded).
     */
    public Uni<Session> confirm(ch.obya.pta.booking.domain.vo.SessionId id, ParticipantId participant, String payment) {
        return sessions.findOne(id)
                .onItem().ifNull().failWith(ch.obya.pta.common.domain.util.CommonProblem.EntityNotFound.toException("Session", id.id()))
                .flatMap(session -> {
                    if (!session.isAppointment() || !participant.equals(session.appointment().heldFor()))
                        return Uni.createFrom().failure(BookingProblem.NotAHold.toException(id.id(), participant.id()).get());
                    if (session.findBooking(participant).isPresent()) return Uni.createFrom().item(session);
                    var expired = session.appointment().heldUntil() != null && session.appointment().heldUntil().isBefore(java.time.Instant.now());
                    Uni<Void> stillFree = expired ? reclaim(session) : Uni.createFrom().voidItem();
                    return stillFree.replaceWith(() -> {
                                session.bookPaid(participant, payment);
                                return session;
                            })
                            .call(sessions::save)
                            .call(s -> events.publish(new ArrayList<>(s.domainEvents())));
                });
    }

    /** Sets the held slot free (the client gave up paying); a booked appointment stays. */
    public Uni<Void> release(ch.obya.pta.booking.domain.vo.SessionId id, ParticipantId participant) {
        return sessions.findOne(id)
                .onItem().ifNull().failWith(ch.obya.pta.common.domain.util.CommonProblem.EntityNotFound.toException("Session", id.id()))
                .flatMap(session -> session.isAppointment() && participant.equals(session.appointment().heldFor()) && session.bookings().isEmpty()
                        ? sessions.remove(id).call(() -> events.publish(List.of(new ch.obya.pta.booking.domain.event.SessionRemoved(id))))
                        : Uni.createFrom().voidItem());
    }

    /** Removes the holds whose time is over and that nobody booked. */
    @io.quarkus.scheduler.Scheduled(every = "${pta.appointments.hold-cleanup-every:5m}", concurrentExecution = io.quarkus.scheduler.Scheduled.ConcurrentExecution.SKIP)
    public Uni<Void> removeExpiredHolds() {
        return sessions.findExpiredHolds(java.time.Instant.now())
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(s -> sessions.remove(s.id())
                        .call(() -> events.publish(List.of(new ch.obya.pta.booking.domain.event.SessionRemoved(s.id())))))
                .collect().last()
                .replaceWithVoid();
    }

    /** An expired hold's slot, claimed again if nobody took it meanwhile. */
    private Uni<Void> reclaim(Session session) {
        var instructor = session.state().instructor();
        var day = session.state().slot().dow();
        var start = session.startsAt();
        var end = LocalDateTime.of(day, session.state().slot().stop());
        return agenda.version(instructor, day)
                .flatMap(version -> availabilities.findOne(instructor)
                        .flatMap(availability -> busyOf(instructor, day, day, session.id())
                                .flatMap(busy -> availability != null && availability.conflicts(start, end, session.appointment().format(), busy)
                                        ? Uni.createFrom().failure(BookingProblem.SlotNotFree.toException().get())
                                        : agenda.claim(instructor, day, version))));
    }

    private Uni<AppointmentTerms> termsOf(ArticleId article, Format format, int people) {
        return articles.appointmentOf(article)
                .onItem().ifNull().failWith(BookingProblem.NotAnAppointment.toException(article))
                .invoke(terms -> {
                    if (format == null || !terms.formats().contains(format))
                        throw (RuntimeException) BookingProblem.FormatNotOffered.toException(article, format).get();
                    if (people < 1 || people > terms.maxPeople())
                        throw (RuntimeException) BookingProblem.TooManyPeople.toException(terms.maxPeople()).get();
                });
    }

    private record Place(String name, VenueId venue) {
    }

    /** Where it takes place: the client's address, online, or the gym. */
    private Uni<Place> placeOf(Request request) {
        return switch (request.format()) {
            case HOME -> {
                if (blank(request.address()) || blank(request.postcode()))
                    yield Uni.createFrom().failure(BookingProblem.AddressNeeded.toException().get());
                yield Uni.createFrom().item(new Place(request.address().strip() + ", " + request.postcode().strip(), null));
            }
            case REMOTE -> Uni.createFrom().item(new Place("Online", null));
            case GYM -> request.venue() == null
                    ? Uni.createFrom().failure(BookingProblem.VenueNeeded.toException().get())
                    : venues.findOne(request.venue())
                            .onItem().ifNull().failWith(BookingProblem.VenueNeeded.toException())
                            .map(v -> new Place(v.name(), v.id()));
        };
    }

    private record Chosen(InstructorId instructor, long version) {
    }

    /**
     * The first coach for whom the slot is free, with their day's version read before the check: claiming the day at
     * that version makes sure nobody booked it meanwhile.
     */
    private Uni<Chosen> chooseInstructor(Request request, AppointmentTerms terms) {
        var day = request.start().toLocalDate();
        return availabilities.findAll()
                .flatMap(all -> {
                    if (all.isEmpty()) return Uni.createFrom().failure(BookingProblem.NoAvailability.toException().get());
                    var candidates = request.format() == Format.HOME
                            ? all.stream().filter(a -> a.visits(request.postcode())).toList()
                            : all;
                    if (candidates.isEmpty())
                        return Uni.createFrom().failure(BookingProblem.OutsideHomeArea.toException(request.postcode()).get());
                    return Multi.createFrom().iterable(candidates)
                            .onItem().transformToUniAndConcatenate(a -> agenda.version(a.instructor(), day)
                                    .flatMap(version -> busyOf(a.instructor(), day, day)
                                            .map(busy -> a.freeSlots(day, day, terms.duration(), request.format(), busy, LocalDateTime.now())
                                                    .stream().anyMatch(s -> s.start().equals(request.start()))
                                                    ? Optional.of(new Chosen(a.instructor(), version))
                                                    : Optional.<Chosen>empty())))
                            .select().where(Optional::isPresent)
                            .map(Optional::get)
                            .select().first().toUni()
                            .onItem().ifNull().failWith(BookingProblem.SlotNotFree.toException());
                });
    }

    /** The instructor's busy slots between the days: their sessions, and those without an instructor. */
    private Uni<List<Availability.Busy>> busyOf(InstructorId instructor, LocalDate from, LocalDate to) {
        return busyOf(instructor, from, to, null);
    }

    /** The busy slots, but for {@code except}; a hold whose time is over and that nobody booked is free again. */
    private Uni<List<Availability.Busy>> busyOf(InstructorId instructor, LocalDate from, LocalDate to,
                                                ch.obya.pta.booking.domain.vo.SessionId except) {
        var now = java.time.Instant.now();
        return sessions.findInAgendaOf(instructor, from, to)
                .map(list -> list.stream()
                        .filter(s -> !s.id().equals(except))
                        .filter(s -> !(s.isAppointment() && s.appointment().isHold() && s.bookings().isEmpty()
                                && s.appointment().heldUntil() != null && s.appointment().heldUntil().isBefore(now)))
                        .map(s -> new Availability.Busy(s.startsAt(), LocalDateTime.of(s.state().slot().dow(), s.state().slot().stop()),
                                s.isAppointment() && s.appointment().format() == Format.REMOTE))
                        .toList());
    }

    /** One slot per start time, the first coach offering it, in chronological order. */
    private static List<Availability.Slot> merge(List<List<Availability.Slot>> perInstructor) {
        var byStart = new LinkedHashMap<LocalDateTime, Availability.Slot>();
        perInstructor.stream().flatMap(List::stream)
                .sorted(Comparator.comparing(Availability.Slot::start))
                .forEach(slot -> byStart.putIfAbsent(slot.start(), slot));
        return List.copyOf(byStart.values());
    }

    private static String room() {
        var name = new char[20];
        for (int i = 0; i < name.length; i++) name[i] = ROOM[RANDOM.nextInt(ROOM.length)];
        return new String(name);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
