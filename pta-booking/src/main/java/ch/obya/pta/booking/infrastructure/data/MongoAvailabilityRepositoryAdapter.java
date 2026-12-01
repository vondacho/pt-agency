package ch.obya.pta.booking.infrastructure.data;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.vo.InstructorId;

/** Availabilities in MongoDB, one document per instructor. */
@ApplicationScoped
public class MongoAvailabilityRepositoryAdapter implements AvailabilityRepository {

    @Override
    public Uni<Availability> findOne(InstructorId instructor) {
        return MongoAvailabilityEntity.<MongoAvailabilityEntity>findById(instructor.id().toString())
                .onItem().ifNotNull().transform(MongoAvailabilityEntity::toDomain);
    }

    @Override
    public Uni<List<Availability>> findAll() {
        return MongoAvailabilityEntity.<MongoAvailabilityEntity>listAll()
                .map(list -> list.stream().map(MongoAvailabilityEntity::toDomain).toList());
    }

    @Override
    public Uni<Availability> save(Availability availability) {
        return new MongoAvailabilityEntity().set(availability).persistOrUpdate().replaceWith(availability);
    }
}
