package ch.obya.pta.www.auth;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.oidc.OidcRequestContext;
import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.oidc.TenantConfigResolver;
import io.quarkus.oidc.runtime.OidcConfig;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

import ch.obya.pta.common.tenant.edge.Business;
import ch.obya.pta.common.tenant.edge.EdgeTenantResolver;

/**
 * The sign-in of the business the site is reached for: the platform's one sign-in, asked for the business's Keycloak
 * organization ({@code organization:<slug>}), so that its sign-in pages are the business's (name, logo, colours, site
 * and languages, from the organization: see pta-auth's theme). The customer need not be a member: the organization
 * only names the business. One OIDC tenant per business, the default one's settings otherwise; a host no business's
 * site answers at keeps the default tenant.
 */
@ApplicationScoped
public class BusinessSignIn implements TenantConfigResolver {

    /** The Keycloak scope that names the business's organization for the sign-in. */
    static String scopeOf(String business) {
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
        Uni<Optional<String>> business = fixed.isPresent()
                ? Uni.createFrom().item(fixed)
                : businesses.byHost(context.request().authority() != null ? context.request().authority().host()
                        : context.request().getHeader("Host")).map(found -> found.map(Business::id));
        return business.onFailure().recoverWithItem(Optional.empty())
                .map(found -> found.map(this::tenantOf).orElse(null));
    }

    private OidcTenantConfig tenantOf(String business) {
        return tenants.computeIfAbsent(business, b -> {
            var defaults = OidcConfig.getDefaultTenant(oidc);
            var scopes = new java.util.ArrayList<>(defaults.authentication().scopes().orElse(java.util.List.of()));
            scopes.add(scopeOf(b));
            return OidcTenantConfig.builder(defaults).tenantId("business-" + b)
                    .authentication().scopes(scopes).end()
                    .build();
        });
    }
}
