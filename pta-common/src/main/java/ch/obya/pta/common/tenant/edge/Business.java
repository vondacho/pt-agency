package ch.obya.pta.common.tenant.edge;

import java.util.List;
import java.util.Optional;

/** The business a host serves, as pta-tenant registers it, with the names of its brand files. */
public record Business(TenantRegistry.Tenant tenant, List<TenantRegistry.Asset> assets) {

    public String id() {
        return tenant.id();
    }

    public Optional<TenantRegistry.Asset> asset(String name) {
        return assets.stream().filter(a -> a.name().equals(name)).findFirst();
    }
}
