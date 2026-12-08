package ch.obya.pta.invoicing.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;

import ch.obya.pta.common.tenant.TenantContext;

/** The current tenant in queries: every filter of the adapters goes through {@link #filter}. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
class MongoTenantScope {

    static final String FIELD = "tenantId";

    @Inject
    TenantContext context;

    /** The current tenant's slug; fails without tenant. */
    String id() {
        return context.current().value();
    }

    /** {@code filter}, restricted to the current tenant's documents. */
    Bson filter(Bson filter) {
        return Filters.and(Filters.eq(FIELD, id()), filter);
    }

    Bson byId(String id) {
        return filter(Filters.eq("_id", id));
    }
}
