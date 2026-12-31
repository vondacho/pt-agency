package ch.obya.pta.booking.application;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.stream.Collectors;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.tuples.Tuple2;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.event.SessionRemoved;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.*;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.util.EntityFinder;
import lombok.RequiredArgsConstructor;

/**
 * Booking use cases. A session and its bookings are saved as a whole: a session changed concurrently between its load
 * and its save is detected by the repository (optimistic locking, {@code ConcurrentModification}) instead of being
 * silently overwritten. What happened is saved with it, so that the other services are told of all that was saved, and of
 * nothing else.
 */
@ApplicationScoped
@RequiredArgsConstructor
public class BookingService {

    private final SessionRepository sessionRepository;

    private final ArticleStore articleStore;

    private final CustomerProfile clientProfile;

    private final ClientsTold clientsTold;

    /**
     * Books a seat for the participant, or puts them on the waiting list when the session is full.
     * Requires an active subscription of the participant which gives access to the session's article.
     */
    public Uni<Booking> book(SessionId session, ParticipantId participant) {
        return findOne(session)
                .flatMap(it -> findOneSubscription(it, participant).map(su -> Tuple2.of(it, su)))
                .flatMap(it -> makeBooking(it.getItem1(), participant, it.getItem2()));
    }

    /**
     * Cancels the participant's booking; a booked seat only until the course's cancellation deadline. An appointment
     * left without booking is removed: its slot is free again.
     */
    public Uni<Void> cancel(SessionId session, ParticipantId participant) {
        return findOne(session)
                .flatMap(it -> deadlineFor(it, participant).flatMap(hours -> cancelBooking(it, participant, hours)));
    }

    /** The course's cancellation deadline, needed only for a booked seat. */
    private Uni<Integer> deadlineFor(Session session, ParticipantId participant) {
        var bookedSeat = session.findBooking(participant).map(b -> b.status() == Booking.Status.DONE).orElse(false);
        return bookedSeat ? articleStore.cancellationHoursOf(session.articleId()) : Uni.createFrom().nullItem();
    }

    /** Schedules a new session of the article. */
    public Uni<Session> create(ArticleId article, String title, Session.TimeSlot slot, Location location, ch.obya.pta.common.domain.vo.Quota quota,
                               InstructorId instructor, VenueId venue, String note) {
        return create(article, new Session.Plan(title, slot, location, quota, instructor, venue, note), false);
    }

    /** Schedules a new session; with {@code refuseBusy}, not when its instructor leads another one then ({@link InstructorBusy}). */
    public Uni<Session> create(ArticleId article, Session.Plan plan, boolean refuseBusy) {
        return Uni.createFrom().item(() -> {
                    var session = new Session(article, plan.title(), plan.slot(), plan.location(), plan.quota());
                    session.modify().assign(plan.instructor()).host(plan.venue()).annotate(plan.note()).done();
                    return session;
                })
                .call(session -> refuseBusy ? instructorsFree(List.of(session), Map.of()) : Uni.createFrom().voidItem())
                .call(session -> sessionRepository.save(session, List.of(new ch.obya.pta.booking.domain.event.SessionCreated(session.id()))));
    }

    /**
     * Changes a session: its title, time slot, location, quota, instructor, venue or note. The quota cannot go below
     * the seats already booked; seats freed by a higher maximum go to the waiting list, first in first out. A session
     * changed concurrently fails with {@code ConcurrentModification}.
     */
    public Uni<Session> modify(SessionId id, java.util.function.Consumer<Session.Modifier> changes) {
        return modify(id, changes, false);
    }

    /** With {@code refuseBusy}, a new time or instructor is refused when the instructor leads another session then. */
    public Uni<Session> modify(SessionId id, java.util.function.Consumer<Session.Modifier> changes, boolean refuseBusy) {
        return modify(id, changes, refuseBusy, null);
    }

    /** With {@code word}, a few words of the business to the clients whose session moves (null: none). */
    public Uni<Session> modify(SessionId id, java.util.function.Consumer<Session.Modifier> changes, boolean refuseBusy, String word) {
        return findOne(id).invoke(BookingService::notBeingPaid).flatMap(session -> change(List.of(session), s -> {
            var modifier = s.modify();
            changes.accept(modifier);
            modifier.done();
        }, refuseBusy, word)).map(List::getFirst);
    }

    /** How many sessions a series may have: twice a week for a year. */
    public static final int MAX_SERIES = 104;

    /** Schedules a session of the article on each day, as one series: all of them, or none. */
    public Uni<List<Session>> createSeries(ArticleId article, Session.Plan plan, Collection<LocalDate> days, boolean refuseBusy) {
        return Uni.createFrom().item(() -> {
                    var dates = days.stream().distinct().sorted().toList();
                    if (dates.isEmpty() || dates.size() > MAX_SERIES) {
                        throw (RuntimeException) BookingProblem.SeriesInvalid.toException("1 to %d days".formatted(MAX_SERIES)).get();
                    }
                    var series = dates.size() == 1 ? null : SeriesId.create();
                    return dates.stream().map(day -> {
                        var session = new Session(article, plan.title(), plan.slot().toBuilder().dow(day).build(), plan.location(), plan.quota());
                        session.modify().assign(plan.instructor()).host(plan.venue()).annotate(plan.note()).done();
                        return session.inSeries(series);
                    }).toList();
                })
                .call(sessions -> refuseBusy ? instructorsFree(sessions, Map.of()) : Uni.createFrom().voidItem())
                .call(sessions -> sessionRepository.saveAll(sessions, sessions.stream()
                        .<Event>map(s -> new ch.obya.pta.booking.domain.event.SessionCreated(s.id())).toList()));
    }

    /** The session and the later ones of its series, in chronological order; the session only when it has no series. */
    public Uni<List<Session>> following(SessionId id) {
        return findOne(id).flatMap(session -> session.state().series() == null
                ? Uni.createFrom().item(List.of(session))
                : sessionRepository.findInSeries(session.state().series(), session.state().slot().dow())
                        .map(all -> all.stream().filter(s -> !s.startsAt().isBefore(session.startsAt())).toList()));
    }

    /**
     * Changes a session and the later ones of its series: what changes in the session changes in them, the rest stays
     * (see {@link Session#follow}). All of them are changed, or none, e.g. when one has more seats booked than the new
     * maximum. The session changed.
     */
    public Uni<Session> modifyFollowing(SessionId id, Session.Plan plan, boolean refuseBusy) {
        return modifyFollowing(id, plan, refuseBusy, null);
    }

    /** With {@code word}, a few words of the business to the clients whose sessions move (null: none). */
    public Uni<Session> modifyFollowing(SessionId id, Session.Plan plan, boolean refuseBusy, String word) {
        return following(id)
                .invoke(sessions -> sessions.forEach(BookingService::notBeingPaid))
                .flatMap(sessions -> {
                    var before = sessions.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow().plan();
                    return change(sessions, s -> s.follow(before, plan), refuseBusy, word);
                })
                .map(sessions -> sessions.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow());
    }

    /**
     * Gives the session its instructor (null: none); with {@code following}, also the later ones of its series which
     * had the same one, or none as well: another instructor arranged for one date stays. All of them, or none. With
     * {@code refuseBusy}, not when the instructor leads another session then ({@link InstructorBusy}). The sessions
     * changed, in chronological order. {@code word}: a few words of the business to the client whose appointment it is,
     * who is told of someone else (null: none).
     */
    public Uni<List<Session>> assign(SessionId id, InstructorId instructor, boolean following, boolean refuseBusy, String word) {
        return (following ? following(id) : findOne(id).map(List::of))
                .invoke(sessions -> sessions.forEach(BookingService::notBeingPaid))
                .flatMap(sessions -> {
                    var previous = sessions.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow().state().instructor();
                    var alike = sessions.stream().filter(s -> Objects.equals(s.state().instructor(), previous)).toList();
                    return change(alike, s -> s.modify().assign(instructor).done(), refuseBusy, word);
                });
    }

    /** Changes the sessions and saves them together, with what is to be told to their clients. */
    private Uni<List<Session>> change(List<Session> sessions, java.util.function.Consumer<Session> changes, boolean refuseBusy, String word) {
        return Uni.createFrom().deferred(() -> {
            var said = ClientsTold.checked(word);
            var were = ClientsTold.before(sessions);
            return Uni.createFrom().item(sessions)
                .call(all -> {
                    var before = all.stream().collect(java.util.stream.Collectors.toMap(Session::id, Session::plan));
                    all.forEach(changes);
                    return refuseBusy ? instructorsFree(all, before) : Uni.createFrom().voidItem();
                })
                // the change itself, then what it did to the bookings (e.g. waiting participants given a seat)
                .call(all -> clientsTold.changed(were, all, null, said).flatMap(news -> sessionRepository.saveAll(all, with(news,
                        all.stream().flatMap(s -> java.util.stream.Stream.concat(
                                java.util.stream.Stream.<Event>of(new ch.obya.pta.booking.domain.event.SessionModified(s.id())),
                                s.domainEvents().stream()))))));
        });
    }

    /**
     * Fails with {@link InstructorBusy} when a session to save has a new instructor or time ({@code before}: what the
     * sessions were; none: they are new) at which its instructor leads another one.
     */
    private Uni<Void> instructorsFree(List<Session> toSave, Map<SessionId, Session.Plan> before) {
        var moved = toSave.stream()
                .filter(s -> s.state().instructor() != null)
                .filter(s -> {
                    var was = before.get(s.id());
                    return was == null || !s.state().instructor().equals(was.instructor()) || !s.state().slot().equals(was.slot());
                })
                .collect(java.util.stream.Collectors.groupingBy(s -> s.state().instructor()));
        if (moved.isEmpty()) return Uni.createFrom().voidItem();
        var ids = toSave.stream().map(Session::id).collect(java.util.stream.Collectors.toSet());
        var now = java.time.Instant.now();
        return Multi.createFrom().iterable(moved.entrySet())
                .onItem().transformToUniAndConcatenate(entry -> {
                    var days = entry.getValue().stream().map(s -> s.state().slot().dow()).sorted().toList();
                    return sessionRepository.findInAgendaOf(entry.getKey(), days.getFirst(), days.getLast())
                            .map(agenda -> agenda.stream()
                                    .filter(other -> !ids.contains(other.id()) && !other.isExpiredHold(now))
                                    .filter(other -> entry.getValue().stream().anyMatch(other::overlaps))
                                    .toList());
                })
                .collect().asList()
                .invoke(perInstructor -> {
                    var clashes = perInstructor.stream().flatMap(List::stream)
                            .sorted(java.util.Comparator.comparing(Session::startsAt)).toList();
                    if (!clashes.isEmpty()) throw new InstructorBusy(clashes);
                })
                .replaceWithVoid();
    }

    /** The sessions the instructor leads which have not started, in chronological order. */
    public Uni<List<Session>> comingOf(InstructorId instructor) {
        var now = java.time.LocalDateTime.now();
        return sessionRepository.findInAgendaOf(instructor, now.toLocalDate(), now.toLocalDate().plusYears(20))
                .map(all -> all.stream().filter(s -> s.startsAt().isAfter(now)).sorted(java.util.Comparator.comparing(Session::startsAt)).toList());
    }

    /** They stay planned, with nobody to lead them: how many. */
    public Uni<Integer> leaveWithoutInstructor(InstructorId instructor) {
        return comingOf(instructor).flatMap(all -> all.isEmpty() ? Uni.createFrom().item(0)
                : change(all, s -> s.modify().assign(null).done(), false, null).map(List::size));
    }

    /** Cancels a session and the later ones of its series: see {@link #remove}. */
    public Uni<Void> removeFollowing(SessionId id) {
        return removeFollowing(id, null);
    }

    /** With {@code word}, a few words of the business to the clients (null: none). */
    public Uni<Void> removeFollowing(SessionId id, String word) {
        return removeAll(() -> following(id), word);
    }

    /** Tells whether the participant came to the session (null: not told), once it has started. */
    public Uni<Booking> recordAttendance(SessionId id, ParticipantId participant, Booking.Attendance attendance) {
        return findOne(id)
                .flatMap(session -> {
                    var recorded = session.recordAttendance(participant, attendance, java.time.LocalDateTime.now());
                    return sessionRepository.save(session).replaceWith(recorded);
                });
    }

    public Uni<Session> findOne(SessionId id) {
        return EntityFinder.find(Session.class, id, sessionRepository::findOne, CommonProblem.EntityNotFound);
    }

    /**
     * Cancels a session the business had planned: it is removed with its bookings, and what paid for each is given back,
     * but to those who came (see {@link Session#cancelAll}).
     */
    public Uni<Void> remove(SessionId session) {
        return remove(session, null);
    }

    /** With {@code word}, a few words of the business to the clients (null: none). */
    public Uni<Void> remove(SessionId session, String word) {
        return removeAll(() -> findOne(session).map(List::of), word);
    }

    /** How many times sessions booked or changed while they are being cancelled are read again. */
    private static final int REMOVAL_RETRIES = 3;

    private Uni<Void> removeAll(java.util.function.Supplier<Uni<List<Session>>> found, String word) {
        return Uni.createFrom().item(() -> java.util.Optional.ofNullable(ClientsTold.checked(word)))
                .flatMap(said -> Uni.createFrom().deferred(found::get)
                        .invoke(sessions -> sessions.forEach(BookingService::notBeingPaid))
                        .call(sessions -> {
                            var were = ClientsTold.before(sessions);
                            sessions.forEach(Session::cancelAll);
                            return clientsTold.cancelled(were, sessions, said.orElse(null))
                                    .flatMap(news -> sessionRepository.removeAll(sessions, with(news, sessions.stream().flatMap(BookingService::removed))));
                        })
                        .onFailure(BookingService::changedMeanwhile).retry().atMost(REMOVAL_RETRIES))
                .replaceWithVoid();
    }

    /** What happened, then what the clients are to be told of it: saved together. */
    private static List<Event> with(List<? extends Event> news, java.util.stream.Stream<? extends Event> happened) {
        return java.util.stream.Stream.<Event>concat(happened, news.stream()).toList();
    }

    /** What happened to the session's bookings, then to the session, removed. */
    private static java.util.stream.Stream<Event> removed(Session session) {
        return java.util.stream.Stream.concat(session.domainEvents().stream(), java.util.stream.Stream.of(new SessionRemoved(session.id())));
    }

    /** Their client would pay for something else than what they chose, or for nothing. */
    private static void notBeingPaid(Session session) {
        if (session.isBeingPaid()) throw (RuntimeException) BookingProblem.BeingPaid.toException(session.id().id()).get();
    }

    static boolean changedMeanwhile(Throwable f) {
        return f instanceof ch.obya.pta.common.domain.util.Problem.Exception p && BookingProblem.ConcurrentModification.name().equals(p.code());
    }

    private Uni<SubscriptionId> findOneSubscription(Session session, ParticipantId participant) {
        return session.findBooking(participant)
                .map(it -> Uni.createFrom().item(it.subscription()))
                .orElseGet(() -> subscriptionFor(session.articleId(), session.state().slot().dow(), participant, session.id()));
    }

    /**
     * An active subscription of the participant on that day giving access to the article: first a free pass for it (the
     * one ending first) that no other booking reserves, else one sold for such sessions (of two for the same article, the
     * one ending first). Without any, fails with
     * {@code FreePassReserved} when a free pass is reserved, else {@code NoActiveSubscription} (about {@code session}).
     */
    public Uni<SubscriptionId> subscriptionFor(ArticleId article, LocalDate day, ParticipantId participant, Object session) {
        return activeSubscriptionsOf(participant, day)
                // a pass with no session left cannot pay for another one
                .select().where(Subscription::hasCredit)
                .collect().asList()
                .flatMap(held -> {
                    var passes = held.stream()
                            .filter(s -> s.offered() && s.articleId().equals(article))
                            .sorted(Comparator.comparing(s -> s.validity().to()))
                            .toList();
                    return unreserved(passes, participant)
                            .onItem().ifNull().switchTo(() -> eligibleSubscriptions(held.stream()
                                    .filter(s -> !s.offered())
                                    .collect(Collectors.toMap(Subscription::articleId, s -> s, BookingService::endingFirst)), article)
                                    .select().first().toUni())
                            // no eligible subscription: an empty result, not a timeout, so that slow services are not misreported
                            .onItem().ifNull().failWith(passes.isEmpty()
                                    ? BookingProblem.NoActiveSubscription.toException(participant, session, article)
                                    : BookingProblem.FreePassReserved.toException(participant));
                })
                .map(Subscription::id);
    }

    private static Subscription endingFirst(Subscription one, Subscription other) {
        var ends = Comparator.comparing((Subscription s) -> s.validity().to(), Comparator.nullsLast(Comparator.naturalOrder()));
        return ends.compare(other, one) < 0 ? other : one;
    }

    /** The first of the free passes that no booking reserves; null when there is none. */
    private Uni<Subscription> unreserved(List<Subscription> passes, ParticipantId participant) {
        if (passes.isEmpty()) return Uni.createFrom().nullItem();
        return reservedBy(participant).map(reserved -> passes.stream()
                .filter(pass -> !reserved.contains(pass.id()))
                .findFirst().orElse(null));
    }

    /**
     * The subscriptions paying for the participant's bookings to come, confirmed or not: pre-booked and waiting ones are
     * charged once confirmed only. One whose session started without being confirmed reserves nothing any more.
     */
    public Uni<Set<SubscriptionId>> reservedBy(ParticipantId participant) {
        var now = LocalDateTime.now();
        return sessionRepository.findBookedBy(participant, now.toLocalDate()).map(sessions -> sessions.stream()
                .flatMap(s -> s.findBooking(participant).stream()
                        .filter(b -> b.subscription() != null)
                        .filter(b -> b.status() == Booking.Status.DONE || s.startsAt().isAfter(now)))
                .map(Booking::subscription)
                .collect(Collectors.toSet()));
    }

    private Multi<Subscription> activeSubscriptionsOf(ParticipantId participant, LocalDate sessionDate) {
        return clientProfile.validSubscriptionsOf(participant, sessionDate);
    }

    private Multi<Subscription> eligibleSubscriptions(Map<ArticleId, Subscription> subscriptions, ArticleId article) {
        // keep the eligible articles the participant holds a subscription to (Mutiny items can't be null)
        return articleStore.eligibleSubscriptionsFor(article)
                .select().where(subscriptions::containsKey)
                .map(subscriptions::get);
    }

    private Uni<Booking> makeBooking(Session session, ParticipantId participant, SubscriptionId subscriptionId) {
        return Uni.createFrom().deferred(() -> {
            var were = ClientsTold.before(List.of(session));
            var booking = session.book(participant, subscriptionId);
            // theirs may confirm the others
            return clientsTold.changed(were, List.of(session), participant, null)
                    .flatMap(news -> sessionRepository.save(session, with(news, session.domainEvents().stream())))
                    .replaceWith(booking);
        });
    }

    private Uni<Void> cancelBooking(Session session, ParticipantId participant, Integer cancellationHours) {
        return leaving(session, participant, () -> session.cancel(participant, LocalDateTime.now(), cancellationHours));
    }

    /** The participant's account is closed: their seat is free, even after the deadline (see {@link Session#leave}). */
    Uni<Session.Return> leave(Session session, ParticipantId participant, Integer cancellationHours) {
        var given = new java.util.concurrent.atomic.AtomicReference<Session.Return>();
        return leaving(session, participant, () -> given.set(session.leave(participant, LocalDateTime.now(), cancellationHours)))
                .map(x -> given.get());
    }

    private Uni<Void> leaving(Session session, ParticipantId participant, Runnable change) {
        return Uni.createFrom().deferred(() -> {
            var were = ClientsTold.before(List.of(session));
            change.run();
            if (session.isAppointment() && session.bookings().isEmpty()) {
                return sessionRepository.removeAll(List.of(session), removed(session).toList());
            }
            // their seat may go to someone waiting
            return clientsTold.changed(were, List.of(session), participant, null)
                    .flatMap(news -> sessionRepository.save(session, with(news, session.domainEvents().stream())));
        });
    }
}
