package ch.obya.pta.common.tenant.edge;

import java.util.Map;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import io.quarkus.arc.properties.IfBuildProperty;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantId;

/**
 * In a portal ({@code pta.tenant.edge=true}, a build property), every API request is served for a business: the fixed
 * one, or the one whose portal answers at the request's host; a host no business's portal answers at gets 404. The
 * business is then the request's tenant ({@link TenantContext}), named to the services by {@link
 * ch.obya.pta.common.tenant.TenantHeadersFactory}. A suspended business's portals answer 503.
 */
@IfBuildProperty(name = "pta.tenant.edge", stringValue = "true")
public class EdgeTenantFilter {

    @Inject
    EdgeTenantResolver resolver;

    @Inject
    CurrentBusiness current;

    @Inject
    TenantContext context;

    @ServerRequestFilter
    public Uni<Response> resolve(ContainerRequestContext request) {
        var fixed = resolver.fixed();
        if (fixed.isPresent()) {
            context.set(TenantId.of(fixed.get()));
            return Uni.createFrom().nullItem();
        }
        var uri = request.getUriInfo().getRequestUri();
        var origin = uri.getScheme() + "://" + uri.getRawAuthority();
        return resolver.byHost(uri.getHost()).map(business -> {
            if (business.isEmpty()) {
                return Response.status(404).type("application/problem+json")
                        .entity(Map.of("title", "Not Found", "status", 404,
                                "detail", "No business's portal at %s".formatted(uri.getHost())))
                        .build();
            }
            if ("SUSPENDED".equals(business.get().tenant().status())) {
                return Response.status(503).type("application/problem+json")
                        .entity(Map.of("title", "Service Unavailable", "status", 503, "code", "BusinessSuspended",
                                "detail", "%s is closed for the moment.".formatted(business.get().tenant().name())))
                        .build();
            }
            context.set(TenantId.of(business.get().id()));
            current.byHost(business.get(), origin);
            return null;
        });
    }
}
