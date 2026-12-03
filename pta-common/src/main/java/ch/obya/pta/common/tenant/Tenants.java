package ch.obya.pta.common.tenant;

import java.util.function.Supplier;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.Arc;
import io.smallrye.mutiny.Uni;

/**
 * Work done outside a call (a message received, a scheduled job) for one tenant: the tenant comes from the message or
 * the document, and holds for the whole of the work.
 */
@ApplicationScoped
public class Tenants {

    @Inject
    TenantContext context;

    /**
     * Runs {@code work} for {@code tenant} in a request context of its own, destroyed once the work completes. Always a
     * new one, even within another request or another tenant's work: tenants never share a context.
     */
    public <T> Uni<T> run(TenantId tenant, Supplier<Uni<T>> work) {
        return Uni.createFrom().deferred(() -> {
            var requestContext = Arc.container().requestContext();
            var previous = requestContext.isActive() ? requestContext.getState() : null;
            requestContext.activate();
            var state = requestContext.getState();
            try {
                context.set(tenant);
                return work.get().onTermination().invoke(() -> requestContext.destroy(state));
            } catch (RuntimeException e) {
                requestContext.destroy(state);
                throw e;
            } finally {
                if (previous != null) requestContext.activate(previous);
                else requestContext.deactivate();
            }
        });
    }
}
