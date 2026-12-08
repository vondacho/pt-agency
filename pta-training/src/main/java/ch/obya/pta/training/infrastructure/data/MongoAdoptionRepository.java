package ch.obya.pta.training.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.AdoptionRepository;
import ch.obya.pta.training.domain.Adoption;

/** The adoptions in MongoDB, scoped to the current business. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoAdoptionRepository implements AdoptionRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Adoption>> all() {
        return MongoAdoptionEntity.<MongoAdoptionEntity>find(tenant.filter(Filters.empty())).list()
                .map(l -> l.stream().map(MongoAdoptionEntity::toDomain).toList());
    }

    @Override
    public Uni<Adoption> add(Adoption adoption) {
        var document = MongoAdoptionEntity.of(tenant.id(), adoption);
        return MongoAdoptionEntity.mongoCollection().replaceOne(tenant.byId(document.id), document, new ReplaceOptions().upsert(true))
                .replaceWith(adoption);
    }

    @Override
    public Uni<Boolean> removeUse(UUID exercise) {
        return MongoAdoptionEntity.delete(tenant.filter(Filters.and(Filters.eq("exercise", exercise.toString()),
                Filters.eq("kind", Adoption.Kind.USE.name())))).map(n -> n > 0);
    }

    @Override
    public Uni<Void> forget(UUID exercise) {
        return MongoAdoptionEntity.delete(tenant.filter(Filters.eq("exercise", exercise.toString()))).replaceWithVoid();
    }
}
