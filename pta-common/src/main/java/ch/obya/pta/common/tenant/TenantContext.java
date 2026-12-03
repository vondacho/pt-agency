package ch.obya.pta.common.tenant;

import java.util.Optional;

import jakarta.enterprise.context.RequestScoped;

/**
 * The tenant the current request, message or job acts for. Set by {@link TenantRequestFilter} from the
 * {@value #HEADER} header, or by {@link Tenants#run} outside a request.
 */
@RequestScoped
public class TenantContext {

    public static final String HEADER = "X-PTA-Tenant";

    private TenantId tenant;

    public void set(TenantId tenant) {
        if (this.tenant != null && !this.tenant.equals(tenant)) {
            throw new IllegalStateException("Tenant %s cannot be replaced by %s.".formatted(this.tenant, tenant));
        }
        this.tenant = tenant;
    }

    public Optional<TenantId> find() {
        return Optional.ofNullable(tenant);
    }

    /** @throws IllegalStateException when no tenant is known: a query without tenant must never run */
    public TenantId current() {
        if (tenant == null) throw new IllegalStateException("No tenant in this context.");
        return tenant;
    }
}
