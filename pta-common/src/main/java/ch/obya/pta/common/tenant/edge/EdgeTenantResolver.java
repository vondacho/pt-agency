package ch.obya.pta.common.tenant.edge;

import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.quarkus.arc.properties.IfBuildProperty;
import io.smallrye.mutiny.Uni;

/**
 * Which business a portal serves. Either one, fixed ({@code pta.tenant}), or the one whose portal ({@code pta.portal}:
 * WWW, BACKOFFICE, WORKSPACE) answers at the request's host, as pta-tenant registers it ({@code pta.tenant} left empty).
 * A host's business is kept {@code pta.tenant.cache} (an unknown host too), so pta-tenant is asked about each host once
 * a minute at most.
 */
@ApplicationScoped
@IfBuildProperty(name = "pta.tenant.edge", stringValue = "true")
public class EdgeTenantResolver {

    private static final int MAX_HOSTS = 1000;

    @ConfigProperty(name = "pta.tenant")
    Optional<String> fixed;

    @ConfigProperty(name = "pta.portal", defaultValue = "WWW")
    String portal;

    @ConfigProperty(name = "pta.tenant.cache", defaultValue = "60s")
    Duration ttl;

    @Inject
    @RestClient
    TenantRegistry registry;

    private final ConcurrentHashMap<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(Uni<Optional<Business>> business, long expires) {
    }

    /** The business served whatever the host; empty: by host. */
    public Optional<String> fixed() {
        return fixed.map(String::strip).filter(s -> !s.isEmpty());
    }

    /** The business whose portal answers at the host (a port aside); empty when none. */
    public Uni<Optional<Business>> byHost(String host) {
        var key = bare(host);
        var now = System.currentTimeMillis();
        var cached = cache.get(key);
        if (cached != null && cached.expires() > now) return cached.business();
        if (cache.size() >= MAX_HOSTS) cache.clear();
        var fresh = new Cached[1];
        fresh[0] = new Cached(lookup(key)
                // a failure is not kept: the next request asks again
                .onFailure().invoke(f -> cache.remove(key, fresh[0]))
                .memoize().indefinitely(), now + ttl.toMillis());
        cache.put(key, fresh[0]);
        return fresh[0].business();
    }

    /** Forgets what is known of the hosts (e.g. after a business's brand changed). */
    public void forget() {
        cache.clear();
    }

    private Uni<Optional<Business>> lookup(String host) {
        return registry.byHost(host, portal)
                .flatMap(tenant -> registry.assets(tenant.id()).map(assets -> Optional.of(new Business(tenant, assets))))
                .onFailure(f -> f instanceof WebApplicationException e && e.getResponse().getStatus() == 404)
                .recoverWithItem(Optional.empty());
    }

    static String bare(String host) {
        if (host == null) return "";
        var lower = host.strip().toLowerCase(Locale.ROOT);
        var colon = lower.lastIndexOf(':');
        return colon > 0 && lower.indexOf(']') < colon ? lower.substring(0, colon) : lower;
    }
}
