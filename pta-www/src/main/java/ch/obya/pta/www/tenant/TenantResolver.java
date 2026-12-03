package ch.obya.pta.www.tenant;

import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.mutiny.Uni;

/**
 * Which business this site serves. Either one, fixed ({@code pta.tenant}, its brand in {@code pta.brand.*}), or the one
 * whose site answers at the request's host, as pta-tenant registers it ({@code pta.tenant} left empty). A host's business
 * is kept {@code pta.tenant.cache} (an unknown host too), so pta-tenant is asked about each host once a minute at most.
 */
@ApplicationScoped
public class TenantResolver {

    static final String PORTAL = "WWW";
    private static final int MAX_HOSTS = 1000;

    @ConfigProperty(name = "pta.tenant")
    Optional<String> fixed;

    @ConfigProperty(name = "pta.tenant.cache", defaultValue = "60s")
    Duration ttl;

    @Inject
    @RestClient
    TenantClient registry;

    private final ConcurrentHashMap<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(Uni<Optional<Business>> business, long expires) {
    }

    /** The business this site serves whatever the host; empty: by host. */
    public Optional<String> fixed() {
        return fixed.map(String::strip).filter(s -> !s.isEmpty());
    }

    /** The business whose site answers at the host (a port aside); empty when none. */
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
        return registry.byHost(host, PORTAL)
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
