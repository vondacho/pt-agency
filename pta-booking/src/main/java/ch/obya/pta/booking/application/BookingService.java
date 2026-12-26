package ch.obya.pta.booking.application;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.util.EntityFinder;
import lombok.RequiredArgsConstructor;

/**
 * Booking use cases. A session and its bookings are saved as a whole: a session changed concurrently between its load
 * and its save is detected by the repository (optimistic locking, {@code ConcurrentModification}) instead of being
 * silently overwritten.
 */
@ApplicationScoped
@RequiredArgsConstructor
public class BookingService {

    private final SessionRepository sessionRepository;

    private final ArticleStore articleStore;

    private final CustomerProfile clientProfile;

    private final EventPublisher eventPublisher;

    /**
     * Books a seat for the participant, or puts them on the waiting list when the session is full.
     * Requires an active subscription of the participant which gives access to the session's article.
     */
    public Uni<Booking> book(SessionId session, ParticipantId participant) {
        return findOne(session)
                .flatMap(it -> findOneSubscription(it, participant).map(su -> Tuple2.of(it, su)))
                .flatMap(it -> makeBooking(it.getItem1(), participant, it.getItem2()).map(bo -> Tuple2.of(it.getItem1(), bo)))
                .flatMap(it -> notify(it.getItem1().domainEvents()).replaceWith(it.getItem2()));
    }

    /**
     * Cancels the participant's booking; a booked seat only until the course's cancellation deadline. An appointment
     * left without booking is removed: its slot is free again.
     */
    public Uni<Void> cancel(SessionId session, ParticipantId participant) {
        return findOne(session)
                .flatMap(it -> deadlineFor(it, participant).flatMap(hours -> cancelBooking(it, participant, hours)).replaceWith(it))
                .call(it -> notify(it.domainEvents()))
                .flatMap(it -> it.isAppointment() && it.bookings().isEmpty()
                        ? sessionRepository.remove(it.id()).call(() -> notify(Set.of(new SessionRemoved(it.id()))))
                        : Uni.createFrom().voidItem());
    }

    /** The course's cancellation deadline, needed only for a booked seat. */
    private Uni<Integer> deadlineFor(Session session, ParticipantId participant) {
        var bookedSeat = session.findBooking(participant).map(b -> b.status() == Booking.Status.DONE).orElse(false);
        return bookedSeat ? articleStore.cancellationHoursOf(session.articleId()) : Uni.createFrom().nullItem();
    }

    /** Schedules a new session of the article. */
    public Uni<Session> create(ArticleId article, String title, Session.TimeSlot slot, Location location, ch.obya.pta.common.domain.vo.Quota quota,
                               InstructorId instructor, VenueId venue, String note) {
        return Uni.createFrom().item(() -> {
                    var session = new Session(article, title, slot, location, quota);
                    session.modify().assign(instructor).host(venue).annotate(note).done();
                    return session;
                })
                .call(sessionRepository::save)
                .call(session -> notify(Set.of(new ch.obya.pta.booking.domain.event.SessionCreated(session.id()))));
    }

    /**
     * Changes a session: its title, time slot, location, quota, instructor, venue or note. The quota cannot go below
     * the seats already booked; seats freed by a higher maximum go to the waiting list, first in first out. A session
     * changed concurrently fails with {@code ConcurrentModification}.
     */
    public Uni<Session> modify(SessionId id, java.util.function.Consumer<Session.Modifier> changes) {
        return findOne(id)
                .invoke(session -> {
                    var modifier = session.modify();
                    changes.accept(modifier);
                    modifier.done();
                })
                .call(sessionRepository::save)
                // the change itself, then what it did to the bookings (e.g. waiting participants given a seat)
                .call(session -> notify(java.util.stream.Stream.concat(
                        java.util.stream.Stream.<Event>of(new ch.obya.pta.booking.domain.event.SessionModified(session.id())),
                        session.domainEvents().stream()).toList()));
    }

    /** How many sessions a series may have: twice a week for a year. */
    public static final int MAX_SERIES = 104;

    /** Schedules a session of the article on each day, as one series: all of them, or none. */
    public Uni<List<Session>> createSeries(ArticleId article, Session.Plan plan, Collection<LocalDate> days) {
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
                .call(sessionRepository::saveAll)
                .call(sessions -> notify(sessions.stream()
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
    public Uni<Session> modifyFollowing(SessionId id, Session.Plan plan) {
        return following(id)
                .invoke(sessions -> {
                    var before = sessions.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow().plan();
                    sessions.forEach(s -> s.follow(before, plan));
                })
                .call(sessionRepository::saveAll)
                .call(sessions -> notify(sessions.stream().flatMap(s -> java.util.stream.Stream.concat(
                        java.util.stream.Stream.<Event>of(new ch.obya.pta.booking.domain.event.SessionModified(s.id())),
                        s.domainEvents().stream())).toList()))
                .map(sessions -> sessions.stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow());
    }

    /** Removes a session and the later ones of its series, with their bookings. */
    public Uni<Void> removeFollowing(SessionId id) {
        return following(id)
                .map(sessions -> sessions.stream().map(Session::id).toList())
                .call(sessionRepository::removeAll)
                .flatMap(ids -> notify(ids.stream().<Event>map(SessionRemoved::new).toList()));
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

    public Uni<Void> remove(SessionId session) {
        return findOne(session)
                .flatMap(c -> sessionRepository.remove(session))
                .call(() -> eventPublisher.publish(Set.of(new SessionRemoved(session))));
    }

    private Uni<SubscriptionId> findOneSubscription(Session session, ParticipantId participant) {
        return session.findBooking(participant)
                .map(it -> Uni.createFrom().item(it.subscription()))
                .orElseGet(() -> subscriptionFor(session.articleId(), session.state().slot().dow(), participant, session.id()));
    }

    /**
     * An active subscription of the participant on that day giving access to the article; fails with
     * {@code NoActiveSubscription} (about {@code session}) when there is none.
     */
    public Uni<SubscriptionId> subscriptionFor(ArticleId article, LocalDate day, ParticipantId participant, Object session) {
        return activeSubscriptionsOf(participant, day)
                // a pass with no session left cannot pay for another one
                .select().where(Subscription::hasCredit)
                .collect().asMap(Subscription::articleId, it -> it)
                .onItem().transformToMulti(it -> eligibleSubscriptions(it, article))
                .select().first().toUni()
                // no eligible subscription: an empty result, not a timeout, so that slow services are not misreported
                .onItem().ifNull().failWith(BookingProblem.NoActiveSubscription.toException(participant, session, article))
                .map(Subscription::id);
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
        return Uni.createFrom()
                .item(() -> session.book(participant, subscriptionId))
                .call(() -> sessionRepository.save(session));
    }

    private Uni<Void> cancelBooking(Session session, ParticipantId participant, Integer cancellationHours) {
        return Uni.createFrom().voidItem()
                .invoke(() -> session.cancel(participant, LocalDateTime.now(), cancellationHours))
                .call(() -> sessionRepository.save(session))
                .replaceWithVoid();
    }

    private Uni<Void> notify(Collection<Event> events) {
        return eventPublisher.publish(events);
    }
}
