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

import ch.obya.pta.training.application.LicenceRepository;
import ch.obya.pta.training.domain.Licence;

/** The licences in MongoDB: the current business's (bought), and those on its packs (sold). * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoLicenceRepository implements LicenceRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Licence>> held() {
        return MongoLicenceEntity.<MongoLicenceEntity>find(tenant.filter(Filters.empty()), Sorts.descending("at")).list()
                .map(l -> l.stream().map(MongoLicenceEntity::toDomain).toList());
    }

    @Override
    public Uni<Licence> heldOf(UUID pack) {
        return MongoLicenceEntity.<MongoLicenceEntity>find(tenant.filter(Filters.eq("pack", pack.toString()))).firstResult()
                .onItem().ifNotNull().transform(MongoLicenceEntity::toDomain);
    }

    @Override
    public Uni<Licence> add(Licence licence) {
        var d = MongoLicenceEntity.of(tenant.id(), licence);
        return MongoLicenceEntity.mongoCollection().replaceOne(tenant.byId(d.id), d, new ReplaceOptions().upsert(true)).replaceWith(licence);
    }

    @Override
    public Uni<List<Sale>> sales() {
        // the seller's view: whom it sold to, not what else they hold
        return MongoLicenceEntity.<MongoLicenceEntity>find(Filters.eq("seller", tenant.id()), Sorts.descending("at")).list()
                .map(l -> l.stream().map(d -> new Sale(d.tenantId, d.toDomain())).toList());
    }
}
