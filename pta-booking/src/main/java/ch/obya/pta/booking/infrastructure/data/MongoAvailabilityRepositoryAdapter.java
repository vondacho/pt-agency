package ch.obya.pta.booking.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.common.domain.util.CommonProblem;

/** Availabilities in MongoDB, one document per instructor, scoped to the current tenant. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoAvailabilityRepositoryAdapter implements AvailabilityRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Availability> findOne(InstructorId instructor) {
        return MongoAvailabilityEntity.<MongoAvailabilityEntity>find(tenant.byId(instructor.id().toString())).firstResult()
                .onItem().ifNotNull().transform(MongoAvailabilityEntity::toDomain);
    }

    @Override
    public Uni<List<Availability>> findAll() {
        return MongoAvailabilityEntity.<MongoAvailabilityEntity>find(tenant.filter(Filters.empty())).list()
                .map(list -> list.stream().map(MongoAvailabilityEntity::toDomain).toList());
    }

    @Override
    public Uni<Void> remove(InstructorId instructor) {
        return MongoAvailabilityEntity.delete(tenant.byId(instructor.id().toString())).replaceWithVoid();
    }

    @Override
    public Uni<Availability> save(Availability availability) {
        var document = new MongoAvailabilityEntity().set(availability);
        document.tenantId = tenant.id();
        // filtered on the tenant too: another tenant's instructor is never replaced, but unknown here (the upsert fails on the key)
        return MongoAvailabilityEntity.<MongoAvailabilityEntity>mongoCollection()
                .replaceOne(tenant.byId(document.id), document, new ReplaceOptions().upsert(true))
                .onFailure(f -> f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .transform(f -> CommonProblem.EntityNotFound.toException("Instructor", availability.instructor().id()).get())
                .replaceWith(availability);
    }
}
