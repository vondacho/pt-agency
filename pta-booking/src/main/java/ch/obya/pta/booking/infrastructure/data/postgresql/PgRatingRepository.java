package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.List;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.booking.domain.repository.RatingRepository;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Ratings;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/** The ratings of the current business's instructors in PostgreSQL: a row per instructor, a JSONB document (pta-storage). */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgRatingRepository implements RatingRepository {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<RatingDocument> ratings;

    @PostConstruct
    void init() {
        ratings = new Documents<>(pool, json, "booking", "rating", RatingDocument.class);
    }

    @Override
    public Uni<List<Ratings>> findAll() {
        return ratings.list(business(), Where.all(), "id").map(l -> l.stream().map(RatingDocument::toDomain).toList());
    }

    /** Another business's instructor is never replaced, but unknown here. */
    @Override
    public Uni<Void> save(Ratings given) {
        var document = new RatingDocument().set(given);
        return ratings.put(business(), document.id, document)
                .onFailure(Documents.IdTakenException.class)
                .transform(f -> CommonProblem.EntityNotFound.toException("Instructor", given.instructor().id()).get())
                .replaceWithVoid();
    }

    @Override
    public Uni<Void> remove(InstructorId instructor) {
        return ratings.delete(business(), instructor.id().toString()).replaceWithVoid();
    }

    private String business() {
        return tenant.current().value();
    }
}
