package ch.obya.pta.common.tenant;

import java.net.URI;

import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

/**
 * Every call to a service names its tenant in the {@value TenantContext#HEADER} header, else is refused (400).
 * Webhooks are the exception: they find their tenant in what they receive.
 */
@Provider
public class TenantRequestFilter implements ContainerRequestFilter {

    @Inject
    TenantContext context;

    @Override
    public void filter(ContainerRequestContext request) {
        if (request.getUriInfo().getPath().startsWith("/webhooks/")) return;
        var header = request.getHeaderString(TenantContext.HEADER);
        if (header == null || header.isBlank()) {
            request.abortWith(problem("Header %s is missing.".formatted(TenantContext.HEADER)));
            return;
        }
        try {
            context.set(TenantId.of(header.trim()));
        } catch (IllegalArgumentException e) {
            request.abortWith(problem(e.getMessage()));
        }
    }

    private static Response problem(String detail) {
        return Response.status(Response.Status.BAD_REQUEST)
                .type("application/problem+json")
                .entity("""
                        {"type":"%s","title":"Bad Request","status":400,"detail":"%s"}"""
                        .formatted(URI.create("about:blank"), detail.replace("\"", "'")))
                .build();
    }
}
