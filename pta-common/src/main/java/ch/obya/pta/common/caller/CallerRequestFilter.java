package ch.obya.pta.common.caller;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

import org.jboss.logging.Logger;

import ch.obya.pta.common.caller.CallersConfig.Mode;

/**
 * Every call says who makes it ({@value CallerKeys#CALLER}) and proves it ({@value CallerKeys#KEY}), else is refused
 * (401); 403 when the caller has nothing to do there. Webhooks are the exception: whoever sends them signs what it sends.
 */
@Provider
@Priority(Priorities.AUTHENTICATION)
public class CallerRequestFilter implements ContainerRequestFilter {

    private static final Logger LOG = Logger.getLogger(CallerRequestFilter.class);
    /** The same warning is told once in this time. */
    private static final long QUIET = 10 * 60_000L;

    private final Map<String, Long> told = new ConcurrentHashMap<>();

    @Inject
    Callers callers;

    @Override
    public void filter(ContainerRequestContext request) {
        if (callers.mode() == Mode.OFF) return;
        var path = Callers.plain(request.getUriInfo().getPath());
        if (path.startsWith("/webhooks/")) return;
        var caller = request.getHeaderString(CallerKeys.CALLER);
        callers.refuses(caller, request.getHeaderString(CallerKeys.KEY), request.getMethod(), path).ifPresent(refusal -> {
            warn(refusal, caller, request.getMethod(), path);
            if (callers.mode() == Mode.REFUSE) request.abortWith(refused(refusal));
        });
    }

    /** Names the caller only once it proved who it is, and the first part of the path only: the rest may name a client. */
    private void warn(Callers.Refusal refusal, String caller, String method, String path) {
        var what = "%s /%s".formatted(method, path.split("/", 3)[1]);
        var who = refusal.known() ? caller : "somebody";
        var warning = "%s asked %s: %s".formatted(who, what, refusal.reason());
        var now = System.currentTimeMillis();
        // somebody asking for what does not exist never gets here: the warnings are as many as the resources
        var last = told.put(warning, now);
        if (last != null && now - last < QUIET) {
            told.put(warning, last);
            return;
        }
        LOG.warnf("%s%s", warning, callers.mode() == Mode.TELL ? " (answered: PTA_CALLERS=tell)" : "");
    }

    private static Response refused(Callers.Refusal refusal) {
        var status = refusal.known() ? Response.Status.FORBIDDEN : Response.Status.UNAUTHORIZED;
        return Response.status(status)
                .type("application/problem+json")
                .entity("""
                        {"type":"about:blank","title":"%s","status":%d,"detail":"%s"}"""
                        .formatted(status.getReasonPhrase(), status.getStatusCode(),
                                refusal.known() ? "This is not for this caller." : "The caller is not known."))
                .build();
    }
}
