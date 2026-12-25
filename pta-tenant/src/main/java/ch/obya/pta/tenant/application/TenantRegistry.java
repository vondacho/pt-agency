package ch.obya.pta.tenant.application;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.tenant.domain.Asset;
import ch.obya.pta.tenant.domain.Tenant;

/** The businesses on the platform: registered by the platform's operator, found by the portals by their host. */
@ApplicationScoped
public class TenantRegistry {

    @Inject
    TenantStore store;

    public Uni<List<Tenant>> all() {
        return store.findAll();
    }

    /** The tenant, or a null item. */
    public Uni<Tenant> one(String id) {
        return store.findOne(id);
    }

    /** The tenant a portal serves at a host (its port aside), or a null item. */
    public Uni<Tenant> byHost(String host, Tenant.Portal portal) {
        return store.findByHost(host, portal);
    }

    /** Registers or changes the tenant; true when registered. */
    public Uni<Boolean> save(Tenant tenant) {
        return store.save(tenant);
    }

    public Uni<List<Asset>> assets(String tenant) {
        return store.assetsOf(tenant);
    }

    /** The file with its content, or a null item. */
    public Uni<Asset.Content> asset(String tenant, String name) {
        return store.asset(tenant, name);
    }

    /** Stores a brand file of a registered tenant; a null item when the tenant is unknown. */
    public Uni<Asset> saveAsset(String tenant, String name, byte[] bytes) {
        if (Asset.typeOf(name).isEmpty()) {
            return Uni.createFrom().failure(new IllegalArgumentException("%s is not a brand file name".formatted(name)));
        }
        return store.findOne(tenant).onItem().ifNotNull().transformToUni(t -> store.saveAsset(tenant, name, bytes));
    }

    public Uni<Boolean> removeAsset(String tenant, String name) {
        return store.removeAsset(tenant, name);
    }

    /**
     * Removes a demo tenant with its files: false when there is none. A business that is not a demo one is not removed
     * ({@link NotDemo}): its data lives on in the other services.
     */
    public Uni<Boolean> remove(String tenant) {
        return store.findOne(tenant).flatMap(t -> {
            if (t == null) return Uni.createFrom().item(false);
            if (!t.demo()) return Uni.createFrom().failure(new NotDemo("%s is not a demo business: it is not removed.".formatted(tenant)));
            return store.remove(tenant);
        });
    }

    public static class NotDemo extends RuntimeException {
        public NotDemo(String message) {
            super(message);
        }
    }
}
