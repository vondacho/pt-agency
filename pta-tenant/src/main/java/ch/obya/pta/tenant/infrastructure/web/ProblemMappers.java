package ch.obya.pta.tenant.infrastructure.web;

import java.util.LinkedHashMap;

import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.ValueInstantiationException;

import ch.obya.pta.tenant.application.TenantStore;

/** A tenant or a file refused (400), a host already another's, a real business to remove or to turn
 * into a demo one (409), a tenant changed meanwhile (412): as problem details. */
public class ProblemMappers {

    @ServerExceptionMapper
    public Response invalid(IllegalArgumentException e) {
        return problem(400, "Bad Request", e.getMessage());
    }

    @ServerExceptionMapper
    public Response unreadable(ValueInstantiationException e) {
        var cause = e.getCause() != null ? e.getCause().getMessage() : e.getOriginalMessage();
        return problem(400, "Bad Request", cause);
    }

    @ServerExceptionMapper
    public Response unreadable(JacksonException e) {
        return problem(400, "Bad Request", e.getOriginalMessage());
    }

    @ServerExceptionMapper
    public Response taken(TenantStore.HostTaken e) {
        return problem(409, "Conflict", e.getMessage());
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

    private static Response problem(int status, String title, String detail) {
        var body = new LinkedHashMap<String, Object>();
        body.put("title", title);
        body.put("status", status);
        body.put("detail", detail);
        return Response.status(status).type("application/problem+json").entity(body).build();
    }
}
