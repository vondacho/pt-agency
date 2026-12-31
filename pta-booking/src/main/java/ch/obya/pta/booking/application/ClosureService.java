package ch.obya.pta.booking.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.event.SessionRemoved;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import lombok.RequiredArgsConstructor;

/**
 * A client's account is closed (pta-customer says so): their bookings to come are cancelled, and the slots held while
 * they pay are free again. A session already begun stays as it was.
 */
@ApplicationScoped
@RequiredArgsConstructor
public class ClosureService {

    /** How many times a session changed meanwhile is read again. */
    private static final int RETRIES = 3;

    private final SessionRepository sessions;

    private final ArticleStore articles;

    private final BookingService bookings;

    /** A booking to come, and what cancelling it gives back; {@code subscription}: what paid, or was to pay, for it, if any. */
    public record Lost(Session session, SubscriptionId subscription, Session.Return given) {
    }

    private record ToLeave(Session session, Booking booking, Integer cancellationHours) {
    }

    /** What closing the participant's account now would cancel, in chronological order. */
    public Uni<List<Lost>> wouldLose(ParticipantId participant) {
        var now = LocalDateTime.now();
        return toLeave(participant, Instant.now()).map(all -> all.stream()
                .map(l -> new Lost(l.session(), l.booking().subscription(), l.session().returnOf(l.booking(), now, l.cancellationHours()))).toList());
    }

    /**
     * Cancels what the participant booked before {@code before}; what they booked since, their account open again, stays.
     * Asked again, it finds nothing more. Nothing is cancelled unless every course's deadline is known.
     */
    public Uni<List<Lost>> close(ParticipantId participant, Instant before) {
        return toLeave(participant, before)
                .flatMap(all -> Multi.createFrom().iterable(all)
                        .onItem().transformToUniAndConcatenate(l -> leave(l.session().id(), participant, before, l.cancellationHours()))
                        .collect().asList())
                .call(() -> release(participant, before));
    }

    private Uni<List<ToLeave>> toLeave(ParticipantId participant, Instant before) {
        var now = LocalDateTime.now();
        return sessions.findBookedBy(participant, now.toLocalDate())
                .flatMap(all -> Multi.createFrom().iterable(all)
                        .filter(s -> s.startsAt().isAfter(now))
                        .filter(s -> s.findBooking(participant).filter(b -> b.bookedAt().isBefore(before)).isPresent())
                        .onItem().transformToUniAndConcatenate(s -> {
                            var booking = s.findBooking(participant).orElseThrow();
                            return deadline(s, booking).map(hours -> new ToLeave(s, booking, hours.orElse(null)));
                        })
                        .collect().asList());
    }

    /** The course's deadline, needed only for a booked seat. */
    private Uni<java.util.Optional<Integer>> deadline(Session session, Booking booking) {
        return booking.status() != Booking.Status.DONE ? Uni.createFrom().item(java.util.Optional.empty())
                : articles.cancellationHoursOf(session.articleId()).map(java.util.Optional::ofNullable);
    }

    /** Read again: it may have changed since, e.g. another client whose account is closed at the same time. Empty: gone meanwhile. */
    private Uni<Lost> leave(SessionId id, ParticipantId participant, Instant before, Integer cancellationHours) {
        return Uni.createFrom().deferred(() -> sessions.findOne(id))
                .flatMap(session -> {
                    var booking = session == null ? null : session.findBooking(participant).filter(b -> b.bookedAt().isBefore(before)).orElse(null);
                    if (booking == null) return Uni.createFrom().<Lost>nullItem();
                    return bookings.leave(session, participant, cancellationHours).map(given -> new Lost(session, booking.subscription(), given));
                })
                .onFailure(BookingService::changedMeanwhile).retry().atMost(RETRIES);
    }

    /**
     * Erases what tells who the participant was, their account being closed for long (pta-customer says so): where they
     * live, and what was noted on their appointments. The sessions stay, and nobody is told. Asked again, nothing changes.
     */
    public Uni<Void> forget(ParticipantId participant) {
        return sessions.findBookedBy(participant, LocalDate.EPOCH)
                .flatMap(all -> Multi.createFrom().iterable(all)
                        .filter(s -> s.appointment() != null)
                        .onItem().transformToUniAndConcatenate(s -> anonymous(s.id()))
                        .collect().asList())
                .replaceWithVoid();
    }

    private Uni<Void> anonymous(SessionId id) {
        return Uni.createFrom().deferred(() -> sessions.findOne(id))
                .flatMap(session -> {
                    if (session == null || !session.anonymous()) return Uni.createFrom().voidItem();
                    return sessions.save(session, List.of());
                })
                .onFailure(BookingService::changedMeanwhile).retry().atMost(RETRIES);
    }

    /** The slots kept for them: whatever they pay for one from now on is given back. */
    private Uni<Void> release(ParticipantId participant, Instant before) {
        return sessions.findHeldFor(participant)
                .flatMap(all -> Multi.createFrom().iterable(all)
                        .filter(s -> s.appointment().heldUntil() == null || s.appointment().heldUntil().isBefore(before.plus(AppointmentService.HOLD)))
                        .onItem().transformToUniAndConcatenate(s -> sessions.removeAll(List.of(s), List.of(new SessionRemoved(s.id())))
                                // paid at that very moment: asked again, it is a booking to cancel
                                .onFailure(BookingService::changedMeanwhile).recoverWithNull())
                        .collect().asList())
                .replaceWithVoid();
    }
}
