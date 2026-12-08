package ch.obya.pta.booking.domain.repository;

import java.time.LocalDate;
import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.common.domain.repository.EntityRepository;

public interface SessionRepository extends EntityRepository<Session, SessionId, Session.State> {

    /**
     * Sessions from the given day on where the participant has a booking (booked, pre-booked or waiting),
     * in chronological order.
     */
    Uni<List<Session>> findBookedBy(ParticipantId participant, LocalDate from);

    /** The sessions where the instructor may be busy between the days: theirs, and those without an instructor. */
    /** Holds whose time is over and that nobody booked. */
    Uni<List<Session>> findExpiredHolds(java.time.Instant now);

    /** The businesses having holds whose time is over: the cleanup runs for each of them. Not scoped to the current one. */
    Uni<List<String>> tenantsWithExpiredHolds(java.time.Instant now);

    Uni<List<Session>> findInAgendaOf(ch.obya.pta.booking.domain.vo.InstructorId instructor, LocalDate from, LocalDate to);
}
