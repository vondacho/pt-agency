package ch.obya.pta.training.infrastructure.data;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.PurchaseRepository;
import ch.obya.pta.training.domain.Purchase;

/** The packs customers bought, in MongoDB. Kept for later: active with the build profile {@code mongodb} only. */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoPurchaseRepository implements PurchaseRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Purchase>> of(UUID customer) {
        return MongoPurchaseEntity.<MongoPurchaseEntity>find(tenant.filter(Filters.eq("customer", customer.toString())), Sorts.descending("at")).list()
                .map(l -> l.stream().map(MongoPurchaseEntity::toDomain).toList());
    }

    @Override
    public Uni<Purchase> add(Purchase purchase) {
        var d = MongoPurchaseEntity.of(tenant.id(), purchase);
        return MongoPurchaseEntity.<MongoPurchaseEntity>find(tenant.byId(d.id)).firstResult().flatMap(held -> held != null
                ? Uni.createFrom().item(held.toDomain())
                : MongoPurchaseEntity.mongoCollection().replaceOne(tenant.byId(d.id), d, new ReplaceOptions().upsert(true)).replaceWith(purchase));
    }

    @Override
    public Uni<Boolean> soldExercise(UUID exercise) {
        return MongoPurchaseEntity.count(tenant.filter(Filters.eq("exercises", exercise.toString()))).map(n -> n > 0);
    }

    @Override
    public Uni<Boolean> sold(UUID pack) {
        return MongoPurchaseEntity.count(tenant.filter(Filters.eq("pack", pack.toString()))).map(n -> n > 0);
    }
}
