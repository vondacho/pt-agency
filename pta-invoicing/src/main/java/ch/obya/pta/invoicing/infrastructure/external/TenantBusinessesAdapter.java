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
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.invoicing.application.Businesses;
import ch.obya.pta.invoicing.domain.InvoicingProblem;

/** pta-tenant, the platform's registry of businesses: a business's currency, kept {@code pta.tenant.cache}. */
@ApplicationScoped
public class TenantBusinessesAdapter implements Businesses {

    @RegisterRestClient(configKey = "tenant")
    @Path("/tenants")
    public interface TenantRegistry {
        record Tenant(String id, String currency) {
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

    private record Cached(Optional<String> currency, long expires) {
    }

    private final ConcurrentHashMap<String, Cached> cache = new ConcurrentHashMap<>();

    @Override
    public Uni<Optional<String>> currency() {
        var business = context.current().value();
        var cached = cache.get(business);
        if (cached != null && cached.expires() > System.currentTimeMillis()) return Uni.createFrom().item(cached.currency());
        return registry.tenant(business)
                .map(t -> Optional.ofNullable(t.currency()).map(c -> c.toLowerCase(java.util.Locale.ROOT)))
                .onFailure(f -> f instanceof WebApplicationException e && e.getResponse().getStatus() == 404)
                .recoverWithItem(Optional.empty())
                .onFailure().transform(f -> InvoicingProblem.ServiceUnavailable.toException("pta-tenant", f.getMessage()).get())
                .invoke(c -> cache.put(business, new Cached(c, System.currentTimeMillis() + ttl.toMillis())));
    }
}
