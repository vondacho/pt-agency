package ch.obya.pta.invoicing.infrastructure.web;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import ch.obya.pta.common.domain.util.Problem;

/** Maps failures to HTTP problem documents; {@code code} lets clients react to a specific problem. */
public class ProblemExceptionMapper {

    @ServerExceptionMapper
    public Response map(Problem.Exception problem) {
        var status = switch (problem.code()) {
            case "NoOrder", "EntityNotFound", "UnknownPack", "UnknownGift" -> 404;
            case "UnknownArticle", "NotForSale", "StartDateInvalid", "AmountInvalid", "PackNotOffered", "NotForBusinesses" -> 422;
            case "AccountClosed", "AlreadyHeld", "TrialForNewcomers", "IllegalTransition", "ConcurrentModification", "OwnAccount", "PackHeld", "DemoBusiness", "SoldOut", "AlreadyBought", "BusinessHolds", "NothingToCollect",
                 "GiftNotPayable", "GiftNotRefundable" -> 409;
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
