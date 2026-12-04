package ch.obya.pta.common.tenant.edge;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.jwt.JsonWebToken;

import io.quarkus.arc.properties.IfBuildProperty;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.HttpSecurityUtils;
import io.smallrye.mutiny.Uni;
import io.vertx.ext.web.RoutingContext;

/**
 * In a portal, a signed-in person's roles are those they have in the business the portal serves for the request (its
 * host's, or the fixed one): {@code staff} at one business is nobody at another. The roles come from the
 * {@value Memberships#CLAIM} claim ({@link Memberships}); the {@link Memberships#BUSINESS_ROLES} granted otherwise (an
 * older realm's realm roles) are dropped. Runs before the HTTP permissions are checked, so a path's
 * {@code roles-allowed} policy already sees them.
 */
@ApplicationScoped
@IfBuildProperty(name = "pta.tenant.edge", stringValue = "true")
public class BusinessRoles implements SecurityIdentityAugmentor {

    @Inject
    EdgeTenantResolver resolver;

    @Override
    public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context) {
        return augment(identity, context, Map.of());
    }

    @Override
    public Uni<SecurityIdentity> augment(SecurityIdentity identity, AuthenticationRequestContext context,
                                         Map<String, Object> attributes) {
        if (identity.isAnonymous() || !(identity.getPrincipal() instanceof JsonWebToken token)) {
            return Uni.createFrom().item(identity);
        }
        var memberships = Memberships.of(token.getClaim(Memberships.CLAIM));
        return business(identity, attributes).map(business -> {
            var roles = new HashSet<>(identity.getRoles());
            roles.removeAll(Memberships.BUSINESS_ROLES);
            business.ifPresent(id -> {
                roles.addAll(memberships.roles(id));
                // an owner runs the business: its back office too
                if (roles.contains("owner")) roles.add("staff");
            });
            if (roles.equals(identity.getRoles())) return identity;
            return QuarkusSecurityIdentity.builder()
                    .setPrincipal(identity.getPrincipal())
                    .setAnonymous(false)
                    .addCredentials(identity.getCredentials())
                    .addAttributes(identity.getAttributes())
                    .addRoles(roles)
                    .addPermissionChecker(identity::checkPermission)
                    .build();
        });
    }

    private Uni<Optional<String>> business(SecurityIdentity identity, Map<String, Object> attributes) {
        var fixed = resolver.fixed();
        if (fixed.isPresent()) return Uni.createFrom().item(fixed);
        var host = host(identity, attributes);
        if (host == null) return Uni.createFrom().item(Optional.empty());
        return resolver.byHost(host).map(found -> found.map(Business::id))
                .onFailure().recoverWithItem(Optional.empty());
    }

    private static String host(SecurityIdentity identity, Map<String, Object> attributes) {
        RoutingContext routing = HttpSecurityUtils.getRoutingContextAttribute(attributes);
        if (routing == null) routing = identity.getAttribute(RoutingContext.class.getName());
        if (routing == null) return null;
        var authority = routing.request().authority();
        return authority != null ? authority.host() : routing.request().getHeader("Host");
    }
}
