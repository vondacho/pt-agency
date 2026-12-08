package ch.obya.pta.invoicing.infrastructure.data.postgresql;

import java.time.Instant;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.invoicing.application.MerchantRepository;
import ch.obya.pta.invoicing.domain.Merchant;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * The businesses' merchant accounts in PostgreSQL: one row per business (its id the business's slug), a JSONB
 * document; scoped to the current business but to find whose an account is. The MongoDB adapter replaces it with the
 * build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgMerchantRepository implements MerchantRepository {

    /** A merchant account as stored. */
    public static class MerchantDocument {
        public String account;
        public boolean chargesEnabled;
        public boolean detailsSubmitted;
        public boolean payoutsEnabled;
        public Instant updatedAt;
    }

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<MerchantDocument> merchants;

    @PostConstruct
    void init() {
        merchants = new Documents<>(pool, json, "invoicing", "merchant", MerchantDocument.class);
    }

    @Override
    public Uni<Merchant> find() {
        var business = tenant.current().value();
        return merchants.find(business, business).onItem().ifNotNull()
                .transform(d -> new Merchant(d.account, d.chargesEnabled, d.detailsSubmitted, d.payoutsEnabled, d.updatedAt));
    }

    @Override
    public Uni<Merchant> save(Merchant merchant) {
        var business = tenant.current().value();
        var d = new MerchantDocument();
        d.account = merchant.account();
        d.chargesEnabled = merchant.chargesEnabled();
        d.detailsSubmitted = merchant.detailsSubmitted();
        d.payoutsEnabled = merchant.payoutsEnabled();
        d.updatedAt = merchant.updatedAt();
        return merchants.put(business, business, d).replaceWith(merchant);
    }

    @Override
    public Uni<String> tenantOfAccount(String account) {
        return merchants.acrossBusinesses(Where.of("data->>'account' = ?", account), null)
                .map(l -> l.isEmpty() ? null : l.get(0).tenant());
    }
}
