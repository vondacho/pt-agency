package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.List;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * The instructors' availability of the current business in PostgreSQL: a row per instructor, a JSONB document
 * (pta-storage). The MongoDB adapter replaces it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgAvailabilityRepository implements AvailabilityRepository {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<AvailabilityDocument> availabilities;

    @PostConstruct
    void init() {
        availabilities = new Documents<>(pool, json, "booking", "availability", AvailabilityDocument.class);
    }

    @Override
    public Uni<Availability> findOne(InstructorId instructor) {
        return availabilities.find(business(), instructor.id().toString()).onItem().ifNotNull().transform(AvailabilityDocument::toDomain);
    }

    @Override
    public Uni<List<Availability>> findAll() {
        return availabilities.list(business(), Where.all(), "id").map(l -> l.stream().map(AvailabilityDocument::toDomain).toList());
    }

    /** Another business's instructor is never replaced, but unknown here. */
    @Override
    public Uni<Availability> save(Availability availability) {
        var document = new AvailabilityDocument().set(availability);
        return availabilities.put(business(), document.id, document)
                .onFailure(Documents.IdTakenException.class)
                .transform(f -> CommonProblem.EntityNotFound.toException("Instructor", availability.instructor().id()).get())
                .replaceWith(availability);
    }

    @Override
    public Uni<Void> remove(InstructorId instructor) {
        return availabilities.delete(business(), instructor.id().toString()).replaceWithVoid();
    }

    private String business() {
        return tenant.current().value();
    }
}
