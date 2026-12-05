package ch.obya.pta.common.tenant.edge;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.properties.IfBuildProperty;
import io.quarkus.oidc.OidcRequestContext;
import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.oidc.TenantConfigResolver;
import io.quarkus.oidc.runtime.OidcConfig;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

/**
 * In a portal, the sign-in of the business the portal is reached for: the platform's one sign-in, asked for that
 * business's Keycloak organization ({@code organization:<slug>}; the default tenant's scopes must name none), so that
 * its sign-in pages are the business's (name, logo, colours, site, languages: see pta-auth's theme) and the
 * {@value Memberships#CLAIM} claim holds the person's roles there. Customers need not be members: the organization only
 * names the business. One OIDC tenant per business, the default one's settings otherwise; a host of no business keeps
 * the default tenant.
 */
@ApplicationScoped
@IfBuildProperty(name = "pta.tenant.edge", stringValue = "true")
public class BusinessSignIn implements TenantConfigResolver {

    /** The Keycloak scope that names the business's organization for the sign-in. */
    public static String scopeOf(String business) {
        return "organization:" + business;
    }

    @Inject
    EdgeTenantResolver businesses;

    @Inject
    OidcConfig oidc;

    private final ConcurrentHashMap<String, OidcTenantConfig> tenants = new ConcurrentHashMap<>();

    @Override
    public Uni<OidcTenantConfig> resolve(RoutingContext context, OidcRequestContext<OidcTenantConfig> request) {
        var fixed = businesses.fixed();
        if (fixed.isPresent()) return Uni.createFrom().item(tenantOf(fixed.get()));
        var authority = context.request().authority();
        var host = authority != null ? authority.host() : context.request().getHeader("Host");
        if (host == null) return Uni.createFrom().nullItem();
        return businesses.byHost(host).map(found -> found.map(Business::id))
                .onFailure().recoverWithItem(Optional.empty())
                .map(found -> found.map(this::tenantOf).orElse(null));
    }

    private OidcTenantConfig tenantOf(String business) {
        return tenants.computeIfAbsent(business, b -> {
            // added to the default tenant's scopes (the builder adds them): those must name no organization, Keycloak
            // refuses two organization scopes
            var defaults = OidcConfig.getDefaultTenant(oidc);
            return OidcTenantConfig.builder(defaults).tenantId("business-" + b)
                    .authentication().scopes(scopeOf(b)).end()
                    .build();
        });
    }
}
