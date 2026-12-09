package ch.obya.pta.common.infrastructure.web;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

/**
 * Failures every service answers as problem documents (RFC 9457: {@code title}, {@code status}, {@code detail}): an
 * {@link HttpProblem}, and a {@link WebApplicationException} without a body of its own (an unknown path, a method not
 * allowed...), as quarkus-resteasy-problem did. The services map their own {@code Problem.Exception}s.
 */
public class ProblemDocuments {

    public static final String TYPE = "application/problem+json";

    @ServerExceptionMapper
    public Response refused(HttpProblem problem) {
        return answer(problem.status(), problem.getMessage());
    }

    @ServerExceptionMapper
    public Response web(WebApplicationException failure) {
        var response = failure.getResponse();
        if (response.hasEntity()) return response;
        return answer(response.getStatus(), failure.getMessage());
    }

    /** A problem document of that status, its title the status's reason. */
    public static Response answer(int status, String detail) {
        var known = Response.Status.fromStatusCode(status);
        var title = known != null ? known.getReasonPhrase() : status == 422 ? "Unprocessable Content" : "Error";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("status", status);
        if (detail != null) body.put("detail", detail);
        return Response.status(status).type(TYPE).entity(body).build();
    }
}
