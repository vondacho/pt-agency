package ch.obya.pta.booking.infrastructure.data;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;

/**
 * Instructors and venues, read from the database.
 */
@ApplicationScoped
public class MongoRegistryAdapter implements InstructorRepository, VenueRepository {

    @Override
    public Uni<Instructor> findOne(InstructorId id) {
        return MongoInstructorEntity.<MongoInstructorEntity>findById(id.id().toString())
                .onItem().ifNotNull().transform(MongoInstructorEntity::toDomain);
    }

    @Override
    public Uni<List<Instructor>> findAll() {
        return MongoInstructorEntity.<MongoInstructorEntity>listAll()
                .map(l -> l.stream().map(MongoInstructorEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Venue>> findAllVenues() {
        return MongoVenueEntity.<MongoVenueEntity>listAll()
                .map(l -> l.stream().map(MongoVenueEntity::toDomain).toList());
    }

    @Override
    public Uni<Venue> findOne(VenueId id) {
        return MongoVenueEntity.<MongoVenueEntity>findById(id.id().toString())
                .onItem().ifNotNull().transform(MongoVenueEntity::toDomain);
    }
}
