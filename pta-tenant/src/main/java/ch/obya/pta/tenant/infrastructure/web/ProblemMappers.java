package ch.obya.pta.tenant.infrastructure.web;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.ValueInstantiationException;

import ch.obya.pta.tenant.application.TenantStore;
import ch.obya.pta.tenant.domain.Refused;

/** A tenant or a file refused (400), a host already another's, a real business to remove or to turn
 * into a demo one (409), a tenant changed meanwhile (412): as problem details. */
public class ProblemMappers {

    @ServerExceptionMapper
    public Response invalid(IllegalArgumentException e) {
        return problem(400, "Bad Request", e.getMessage(), code(e), null);
    }

    @ServerExceptionMapper
    public Response unreadable(ValueInstantiationException e) {
        var cause = e.getCause() != null ? e.getCause().getMessage() : e.getOriginalMessage();
        return problem(400, "Bad Request", cause, code(e.getCause()), null);
    }

    @ServerExceptionMapper
    public Response unreadable(JacksonException e) {
        return problem(400, "Bad Request", e.getOriginalMessage(), code(e.getCause()), null);
    }

    @ServerExceptionMapper
    public Response taken(TenantStore.HostTaken e) {
        return problem(409, "Conflict", e.getMessage(), "HostTaken", Map.of("hosts", String.join(", ", e.hosts())));
    }

    @ServerExceptionMapper
    public Response notDemo(ch.obya.pta.tenant.application.TenantRegistry.NotDemo e) {
        return problem(409, "Conflict", e.getMessage());
    }

    @ServerExceptionMapper
    public Response demoFixed(ch.obya.pta.tenant.application.TenantRegistry.DemoFixed e) {
        return problem(409, "Conflict", e.getMessage());
    }

    @ServerExceptionMapper
    public Response outdated(TenantStore.Outdated e) {
        return problem(412, "Precondition Failed", e.getMessage());
    }

    private static String code(Throwable e) {
        return e instanceof Refused refused ? refused.code() : null;
    }

    private static Response problem(int status, String title, String detail) {
        return problem(status, title, detail, null, null);
    }

    /** @param code what it is about, for the portals to say it in their languages, with the {@code values} it says */
    private static Response problem(int status, String title, String detail, String code, Map<String, String> values) {
        var body = new LinkedHashMap<String, Object>();
        body.put("title", title);
        body.put("status", status);
        body.put("detail", detail);
        if (code != null) body.put("code", code);
        if (values != null) body.put("values", values);
        return Response.status(status).type("application/problem+json").entity(body).build();
    }
}
