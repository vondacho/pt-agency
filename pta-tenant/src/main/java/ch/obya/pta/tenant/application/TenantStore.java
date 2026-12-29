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
     * Creates or replaces the tenant; true when created. With a version, only if the stored one is still at it
     * ({@link Tenant#version()}; 0: if there is none yet), else fails with {@link Outdated}. Fails with {@link HostTaken}
     * when another tenant's portal answers at one of its hosts.
     */
    Uni<Boolean> save(Tenant tenant);

    Uni<List<Asset>> assetsOf(String tenant);

    /** The file with its content, or a null item. */
    Uni<Asset.Content> asset(String tenant, String name);

    /** A null item when there is no such tenant (any more). */
    Uni<Asset> saveAsset(String tenant, String name, byte[] bytes);

    /** True when the file was there. */
    Uni<Boolean> removeAsset(String tenant, String name);

    /** Removes the tenant, its hosts and its files; true when it was there. */
    Uni<Boolean> remove(String tenant);

    /** The tenant changed since it was read. */
    class Outdated extends RuntimeException {
        public Outdated(String tenant) {
            super("%s was changed meanwhile: read it again, then make your change.".formatted(tenant));
        }
    }

    class HostTaken extends RuntimeException {
        private final List<String> hosts;

        public HostTaken(String message) {
            this(message, List.of());
        }

        public HostTaken(String message, List<String> hosts) {
            super(message);
            this.hosts = hosts;
        }

        /** Which ones, with their portal; none: not known. */
        public List<String> hosts() {
            return hosts;
        }
    }
}
