package ch.obya.pta.booking.domain.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.domain.repository.EntityRepository;

/**
 * Sessions, and what happened to them: the events given with a change are saved with it, both or neither, then told to
 * the other services, however often the sending fails or is interrupted.
 */
public interface SessionRepository extends EntityRepository<Session, SessionId, Session.State> {

    /**
     * Sessions from the given day on where the participant has a booking (booked, pre-booked or waiting),
     * in chronological order.
     */
    Uni<List<Session>> findBookedBy(ParticipantId participant, LocalDate from);

    /** The series' sessions from the given day on, in chronological order. */
    Uni<List<Session>> findInSeries(ch.obya.pta.booking.domain.vo.SeriesId series, LocalDate from);

    /** Saves the session and what happened to it, or neither when it was changed meanwhile ({@code ConcurrentModification}). */
    Uni<Void> save(Session session, Collection<Event> events);

    /**
     * Saves the sessions together, and what happened to them: all of them, or none when one was changed meanwhile
     * ({@code ConcurrentModification}).
     */
    Uni<Void> saveAll(List<Session> sessions, Collection<Event> events);

    /** {@link #saveAll(List, Collection)}, with nothing to tell. */
    default Uni<Void> saveAll(List<Session> sessions) {
        return saveAll(sessions, List.of());
    }

    /**
     * Removes the sessions together, saving what happened to them: all of them, or none when one was changed since it was
     * read ({@code ConcurrentModification}).
     */
    Uni<Void> removeAll(List<Session> sessions, Collection<Event> events);

    /** {@link #removeAll(List, Collection)}, with nothing to tell. */
    default Uni<Void> removeAll(List<Session> sessions) {
        return removeAll(sessions, List.of());
    }

    /** Holds whose time is over and that nobody booked. */
    Uni<List<Session>> findExpiredHolds(java.time.Instant now);

    /** The slots held for the participant while they pay, that they have not booked. */
    Uni<List<Session>> findHeldFor(ParticipantId participant);

    /** The businesses having holds whose time is over: the cleanup runs for each of them. Not scoped to the current one. */
    Uni<List<String>> tenantsWithExpiredHolds(java.time.Instant now);

    /** The sessions the instructor leads between the days, appointments included. */
    Uni<List<Session>> findInAgendaOf(ch.obya.pta.booking.domain.vo.InstructorId instructor, LocalDate from, LocalDate to);
}
