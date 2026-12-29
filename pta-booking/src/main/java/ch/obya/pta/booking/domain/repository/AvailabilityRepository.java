package ch.obya.pta.booking.domain.repository;

import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.vo.InstructorId;

public interface AvailabilityRepository {

    /** The instructor's availability, or a null item. */
    Uni<Availability> findOne(InstructorId instructor);

    Uni<List<Availability>> findAll();

    Uni<Availability> save(Availability availability);

    /** The instructor takes no appointments any more. */
    Uni<Void> remove(InstructorId instructor);
}
