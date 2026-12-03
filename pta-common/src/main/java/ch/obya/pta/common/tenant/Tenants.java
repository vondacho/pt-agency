package ch.obya.pta.common.tenant;

import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Uni;

/**
 * Work done outside a request (a message received, a scheduled job) for one tenant: the tenant comes from the
 * message or the document, and holds for the whole of the work.
 */
@ApplicationScoped
public class Tenants {

    @Inject
    TenantContext context;

    /** Runs {@code work} in a request context of its own for {@code tenant}, kept until the returned work completes. */
    @ActivateRequestContext
    public <T> Uni<T> run(TenantId tenant, Supplier<Uni<T>> work) {
        context.set(tenant);
        return work.get();
    }
}
