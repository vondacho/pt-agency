package ch.obya.pta.invoicing.infrastructure.web;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import ch.obya.pta.common.domain.util.Problem;

/** Maps failures to HTTP problem documents; {@code code} lets clients react to a specific problem. */
public class ProblemExceptionMapper {

    /** Takes precedence over the generic mappers of quarkus-resteasy-problem, which would answer 500. */
    static final int BEFORE_LIBRARY_MAPPERS = Priorities.USER - 100;

    @ServerExceptionMapper(priority = BEFORE_LIBRARY_MAPPERS)
    public Response map(Problem.Exception problem) {
        var status = switch (problem.code()) {
            case "NoOrder", "EntityNotFound", "UnknownPack" -> 404;
            case "UnknownArticle", "NotForSale", "StartDateInvalid", "AmountInvalid", "PackNotOffered" -> 422;
            case "AlreadyHeld", "TrialForNewcomers", "IllegalTransition", "ConcurrentModification", "OwnAccount", "PackHeld" -> 409;
            case "PaymentUnavailable", "PaymentsNotConnected" -> 503;
            case "ServiceUnavailable" -> 502;
            default -> 400; // InvalidNotification and invalid attributes
        };
        var known = Response.Status.fromStatusCode(status);
        var title = known != null ? known.getReasonPhrase() : status == 422 ? "Unprocessable Content" : "Error";
        var body = new LinkedHashMap<String, Object>(Map.of("title", title, "status", status, "code", problem.code(),
                "detail", problem.getMessage()));
        return Response.status(status).type("application/problem+json").entity(body).build();
    }
}
