package ch.obya.pta.www.tenant;

import java.util.List;
import java.util.Optional;

/** The business a host serves, as pta-tenant registers it, with the names of its brand files. */
public record Business(TenantClient.Tenant tenant, List<TenantClient.Asset> assets) {

    public String id() {
        return tenant.id();
    }

    public Optional<TenantClient.Asset> asset(String name) {
        return assets.stream().filter(a -> a.name().equals(name)).findFirst();
    }
}
