package ch.obya.pta.tenant.application;

import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.tenant.domain.Asset;
import ch.obya.pta.tenant.domain.Tenant;

public interface TenantStore {

    Uni<List<Tenant>> findAll();

    /** The tenant, or a null item. */
    Uni<Tenant> findOne(String id);

    /** The tenant whose portal answers at the host, or a null item. */
    Uni<Tenant> findByHost(String host, Tenant.Portal portal);

    /**
     * Creates or replaces the tenant; true when created. Fails with {@link HostTaken} when another tenant's portal
     * answers at one of its hosts.
     */
    Uni<Boolean> save(Tenant tenant);

    Uni<List<Asset>> assetsOf(String tenant);

    /** The file with its content, or a null item. */
    Uni<Asset.Content> asset(String tenant, String name);

    Uni<Asset> saveAsset(String tenant, String name, byte[] bytes);

    /** True when the file was there. */
    Uni<Boolean> removeAsset(String tenant, String name);

    /** Removes the tenant, its hosts and its files; true when it was there. */
    Uni<Boolean> remove(String tenant);

    class HostTaken extends RuntimeException {
        public HostTaken(String message) {
            super(message);
        }
    }
}
