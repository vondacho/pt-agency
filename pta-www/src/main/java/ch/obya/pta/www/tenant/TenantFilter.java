package ch.obya.pta.www.tenant;

import java.util.Map;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import io.smallrye.mutiny.Uni;

/**
 * Every API request is served for a business: the fixed one, or the one whose site answers at the request's host; a
 * host no business's site answers at gets 404.
 */
public class TenantFilter {

    @Inject
    TenantResolver resolver;

    @Inject
    CurrentTenant current;

    @ServerRequestFilter
    public Uni<Response> resolve(ContainerRequestContext request) {
        var fixed = resolver.fixed();
        if (fixed.isPresent()) {
            current.fixed(fixed.get());
            return Uni.createFrom().nullItem();
        }
        var uri = request.getUriInfo().getRequestUri();
        var origin = uri.getScheme() + "://" + uri.getRawAuthority();
        return resolver.byHost(uri.getHost()).map(business -> {
            if (business.isEmpty()) {
                return Response.status(404).type("application/problem+json")
                        .entity(Map.of("title", "Not Found", "status", 404,
                                "detail", "No business's site at %s".formatted(uri.getHost())))
                        .build();
            }
            current.byHost(business.get(), origin);
            return null;
        });
    }
}
