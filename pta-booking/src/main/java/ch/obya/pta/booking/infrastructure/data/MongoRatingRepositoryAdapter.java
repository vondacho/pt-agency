package ch.obya.pta.booking.infrastructure.data;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.repository.RatingRepository;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Ratings;
import ch.obya.pta.common.domain.util.CommonProblem;

/** Ratings in MongoDB, one document per instructor, scoped to the current tenant; with the build profile {@code mongodb} only. */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoRatingRepositoryAdapter implements RatingRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Ratings>> findAll() {
        return MongoRatingEntity.<MongoRatingEntity>find(tenant.filter(Filters.empty())).list()
                .map(list -> list.stream().map(MongoRatingEntity::toDomain).toList());
    }

    @Override
    public Uni<Void> save(Ratings ratings) {
        var document = new MongoRatingEntity().set(ratings);
        document.tenantId = tenant.id();
        return MongoRatingEntity.<MongoRatingEntity>mongoCollection()
                .replaceOne(tenant.byId(document.id), document, new ReplaceOptions().upsert(true))
                .onFailure(f -> f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .transform(f -> CommonProblem.EntityNotFound.toException("Instructor", ratings.instructor().id()).get())
                .replaceWithVoid();
    }

    @Override
    public Uni<Void> remove(InstructorId instructor) {
        return MongoRatingEntity.delete(tenant.byId(instructor.id().toString())).replaceWithVoid();
    }
}
