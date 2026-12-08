package ch.obya.pta.training.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.PackRepository;
import ch.obya.pta.training.domain.Pack;

/** The packs in MongoDB, scoped to the current business. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoPackRepository implements PackRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Pack>> all() {
        return MongoPackEntity.<MongoPackEntity>find(tenant.filter(Filters.empty()), Sorts.descending("updatedAt")).list()
                .map(l -> l.stream().map(MongoPackEntity::toDomain).toList());
    }

    @Override
    public Uni<Pack> findOne(UUID id) {
        return MongoPackEntity.<MongoPackEntity>find(tenant.byId(id.toString())).firstResult()
                .onItem().ifNotNull().transform(MongoPackEntity::toDomain);
    }

    @Override
    public Uni<Pack> save(Pack pack) {
        var d = MongoPackEntity.of(tenant.id(), pack);
        return MongoPackEntity.mongoCollection().replaceOne(tenant.byId(d.id), d, new ReplaceOptions().upsert(true)).replaceWith(pack);
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        return MongoPackEntity.delete(tenant.byId(id.toString())).map(n -> n > 0);
    }
}
