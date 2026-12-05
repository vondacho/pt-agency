package ch.obya.pta.training.infrastructure.web;

import java.util.LinkedHashMap;

import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.exc.ValueInstantiationException;


/** What is refused (400) or unknown (404): as problem details. */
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
    public Response unreadable(JsonProcessingException e) {
        return problem(400, "Bad Request", e.getOriginalMessage());
    }

    @ServerExceptionMapper
    public Response unknown(jakarta.ws.rs.NotFoundException e) {
        return problem(404, "Not Found", e.getMessage());
    }

    private static Response problem(int status, String title, String detail) {
        var body = new LinkedHashMap<String, Object>();
        body.put("title", title);
        body.put("status", status);
        body.put("detail", detail);
        return Response.status(status).type("application/problem+json").entity(body).build();
    }
}

