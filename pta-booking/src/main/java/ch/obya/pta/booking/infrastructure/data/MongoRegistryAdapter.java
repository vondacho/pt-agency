package ch.obya.pta.booking.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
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
 * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoRegistryAdapter implements InstructorRepository, VenueRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Instructor> findOne(InstructorId id) {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNotNull().transform(MongoInstructorEntity::toDomain);
    }

    @Override
    public Uni<List<Instructor>> findAll() {
        return members().map(l -> l.stream().map(Member::instructor).toList());
    }

    @Override
    public Uni<List<Instructor>> findEveryone() {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.filter(Filters.empty())).list()
                .map(l -> l.stream().map(MongoInstructorEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Member>> members() {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.filter(Filters.ne("left", true))).list()
                .map(l -> l.stream().map(e -> new Member(e.toDomain(), e.account)).toList());
    }

    @Override
    public Uni<Instructor> findFormer(String account) {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.filter(Filters.and(Filters.eq("formerAccount", account), Filters.eq("left", true))))
                .firstResult().onItem().ifNotNull().transform(MongoInstructorEntity::toDomain);
    }

    @Override
    public Uni<Boolean> leave(InstructorId id) {
        return MongoInstructorEntity.<MongoInstructorEntity>find(tenant.byId(id.id().toString())).firstResult().flatMap(e -> {
            if (e == null) return Uni.createFrom().item(false);
            if (e.account != null) e.formerAccount = e.account;
            e.account = null;
            e.left = true;
            return e.persistOrUpdate().replaceWith(true);
        });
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
    public Uni<Void> save(Instructor instructor, String account) {
        var e = new MongoInstructorEntity();
        e.id = instructor.id().id().toString();
        e.tenantId = tenant.id();
        e.name = instructor.name();
        e.bio = instructor.bio();
        e.account = account;
        return e.persistOrUpdate().replaceWithVoid();
    }

    @Override
    public Uni<Boolean> remove(InstructorId id) {
        return MongoInstructorEntity.delete(tenant.byId(id.id().toString())).map(n -> n > 0);
    }

    @Override
    public Uni<Void> save(Venue venue) {
        var e = new MongoVenueEntity();
        e.id = venue.id().id().toString();
        e.tenantId = tenant.id();
        e.name = venue.name();
        e.address = venue.address();
        e.accessNotes = venue.accessNotes();
        e.mapUrl = venue.mapUrl();
        e.position = MongoVenueEntity.PositionDocument.of(venue.position());
        e.country = venue.country();
        return e.persistOrUpdate().replaceWithVoid();
    }

    @Override
    public Uni<Boolean> remove(VenueId id) {
        return MongoVenueEntity.delete(tenant.byId(id.id().toString())).map(n -> n > 0);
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
