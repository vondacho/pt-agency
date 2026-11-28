package ch.obya.pta.backoffice.auth;

import java.util.Set;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import ch.obya.pta.backoffice.Problems;

/**
 * State-changing calls must carry the {@value #HEADER} header, which the SPA sets on every request. A cross-site page
 * cannot send a custom header without a CORS preflight, which the back office never grants: together with the Lax
 * session cookie, this protects the staff's actions from CSRF.
 */
public class RequestHeaderFilter {

    public static final String HEADER = "X-PTA-Request";

    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");

    /** A 403 problem for a state-changing call without the header; null lets the call through. */
    @ServerRequestFilter
    public Response requireHeader(ContainerRequestContext request) {
        if (!SAFE.contains(request.getMethod()) && !"1".equals(request.getHeaderString(HEADER))) {
            return Problems.problem(403, "Missing " + HEADER + " header.").getResponse();
        }
        return null;
    }
}
