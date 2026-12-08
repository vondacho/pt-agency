package ch.obya.pta.invoicing.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.MerchantRepository;
import ch.obya.pta.invoicing.domain.Merchant;

/** The businesses' merchant accounts in MongoDB; scoped to the current business but to find whose an account is. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoMerchantRepositoryAdapter implements MerchantRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Merchant> find() {
        return MongoMerchantEntity.<MongoMerchantEntity>find(tenant.byId(tenant.id())).firstResult()
                .onItem().ifNotNull().transform(MongoMerchantEntity::toDomain);
    }

    @Override
    public Uni<Merchant> save(Merchant merchant) {
        var document = MongoMerchantEntity.of(tenant.id(), merchant);
        return MongoMerchantEntity.mongoCollection()
                .replaceOne(tenant.byId(document.id), document, new ReplaceOptions().upsert(true))
                .replaceWith(merchant);
    }

    @Override
    public Uni<String> tenantOfAccount(String account) {
        return MongoMerchantEntity.<MongoMerchantEntity>find(Filters.eq("account", account)).firstResult()
                .onItem().ifNotNull().transform(e -> e.tenantId);
    }
}
