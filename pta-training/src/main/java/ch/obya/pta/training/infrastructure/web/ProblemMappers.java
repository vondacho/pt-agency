package ch.obya.pta.training.infrastructure.web;

import java.util.LinkedHashMap;

import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.ValueInstantiationException;

import ch.obya.pta.training.application.Refused;

/** What is refused (400; 409 and 422 as things are now) or unknown (404): as problem details. */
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
    public Response unknown(jakarta.ws.rs.NotFoundException e) {
        return problem(404, "Not Found", e.getMessage());
    }

    @ServerExceptionMapper
    public Response refused(Refused e) {
        return e.reason() == Refused.Reason.NOTHING_LEFT
                ? problem(422, "Unprocessable Content", e.reason().code(), e.getMessage())
                : problem(409, "Conflict", e.reason().code(), e.getMessage());
    }

    private static Response problem(int status, String title, String detail) {
        return problem(status, title, null, detail);
    }

    private static Response problem(int status, String title, String code, String detail) {
        var body = new LinkedHashMap<String, Object>();
        body.put("title", title);
        body.put("status", status);
        if (code != null) body.put("code", code);
        body.put("detail", detail);
        return Response.status(status).type("application/problem+json").entity(body).build();
    }
}

