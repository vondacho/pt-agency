package ch.obya.pta.invoicing.infrastructure.external;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.invoicing.application.Businesses;
import ch.obya.pta.invoicing.domain.InvoicingProblem;

/** pta-tenant, the platform's registry of businesses: a business's currency and whether it is a demo, kept {@code pta.tenant.cache}. */
@ApplicationScoped
public class TenantBusinessesAdapter implements Businesses {

    @RegisterRestClient(configKey = "tenant")
    @RegisterProvider(CallerSignature.class)
    @Path("/tenants")
    public interface TenantRegistry {
        record Tenant(String id, String currency, boolean demo) {
        }

        @GET
        @Path("{id}")
        Uni<Tenant> tenant(@RestPath String id);
    }

    @Inject
    @RestClient
    TenantRegistry registry;

    @Inject
    TenantContext context;

    @ConfigProperty(name = "pta.tenant.cache", defaultValue = "60s")
    Duration ttl;

    private record Cached(Optional<TenantRegistry.Tenant> tenant, long expires) {
    }

    private final ConcurrentHashMap<String, Cached> cache = new ConcurrentHashMap<>();

    @Override
    public Uni<Optional<String>> currency() {
        return tenant().map(t -> t.map(TenantRegistry.Tenant::currency).map(c -> c.toLowerCase(java.util.Locale.ROOT)));
    }

    @Override
    public Uni<Boolean> demo() {
        return tenant().map(t -> t.map(TenantRegistry.Tenant::demo).orElse(false));
    }

    @Override
    public Uni<Boolean> demo(String business) {
        return tenant(business).map(t -> t.map(TenantRegistry.Tenant::demo).orElse(false));
    }

    /** The current business as pta-tenant registers it; empty when it does not know it. */
    private Uni<Optional<TenantRegistry.Tenant>> tenant() {
        return tenant(context.current().value());
    }

    private Uni<Optional<TenantRegistry.Tenant>> tenant(String business) {
        var cached = cache.get(business);
        if (cached != null && cached.expires() > System.currentTimeMillis()) return Uni.createFrom().item(cached.tenant());
        return registry.tenant(business)
                .map(Optional::ofNullable)
                .onFailure(f -> f instanceof WebApplicationException e && e.getResponse().getStatus() == 404)
                .recoverWithItem(Optional.empty())
                .onFailure().transform(f -> InvoicingProblem.ServiceUnavailable.toException("pta-tenant", f.getMessage()).get())
                .invoke(t -> cache.put(business, new Cached(t, System.currentTimeMillis() + ttl.toMillis())));
    }
}
