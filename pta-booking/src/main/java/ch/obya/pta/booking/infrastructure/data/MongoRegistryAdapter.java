package ch.obya.pta.booking.infrastructure.data;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.client.model.Filters;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;

/**
 * Instructors and venues of the current tenant, read from the database.
 */
@ApplicationScoped
public class MongoRegistryAdapter implements InstructorRepository, VenueRepository {

    @Inject
    TenantScope tenant;

    @Override
    public Uni<Instructor> findOne(InstructorId id) {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNotNull().transform(MongoInstructorEntity::toDomain);
    }

    @Override
    public Uni<List<Instructor>> findAll() {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.filter(Filters.empty())).list()
                .map(l -> l.stream().map(MongoInstructorEntity::toDomain).toList());
    }

    @Override
    public Uni<Instructor> findByAccount(String account) {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.filter(Filters.eq("account", account))).firstResult()
                .onItem().ifNotNull().transform(MongoInstructorEntity::toDomain);
    }

    @Override
    public Uni<List<Engagement>> engagementsOf(String account) {
        // across businesses: the platform's own query (no tenant)
        return MongoInstructorEntity.<MongoInstructorEntity>find(Filters.eq("account", account), com.mongodb.client.model.Sorts.ascending("tenantId"))
                .list().map(l -> l.stream().map(e -> new Engagement(e.tenantId, e.toDomain())).toList());
    }

    @Override
    public Uni<List<Venue>> findAllVenues() {
        return MongoVenueEntity.<MongoVenueEntity>find(tenant.filter(Filters.empty())).list()
                .map(l -> l.stream().map(MongoVenueEntity::toDomain).toList());
    }

    @Override
    public Uni<Venue> findOne(VenueId id) {
        return MongoVenueEntity.<MongoVenueEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNotNull().transform(MongoVenueEntity::toDomain);
    }
}
