package ch.obya.pta.customer.infrastructure.web;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import ch.obya.pta.common.domain.util.Problem;

/**
 * Maps domain problems to HTTP problem documents; the {@code code} member lets clients react to a specific problem.
 */
public class ProblemExceptionMapper {

    @ServerExceptionMapper
    public Response map(Problem.Exception problem) {
        var status = switch (problem.code()) {
            case "EntityNotFound", "NoCustomer", "InvitationUnknown", "GiftUnknown", "RewardUnknown" -> 404;
            case "AccountClosed", "ClosedByBusiness", "AccountErased", "AccountNotClosed", "ClosingUnderWay", "AlreadyExisting", "RequestAlreadyPending", "SubscriptionOverlapsExisting", "RequestOfOtherArticle",
                 "SubscriptionWithoutCredit", "TrialForNewcomers", "FreePassAlreadyHeld",
                 "InvitationsUnavailable", "InvitationNotOpen", "InvitationForNewClients", "InvitationAlreadySent",
                 "AlreadyClient", "AddressNotInvitable",
                 "GiftsUnavailable", "GiftNotOpen", "GiftPaid", "RewardNotOpen" -> 409;
            case "ClientsMayNotInvite" -> 403;
            case "InvitationLimitReached", "GiftLimitReached" -> 429;
            case "RequestNotPending", "UnknownArticle", "NotASession", "SessionNotOffered", "NotGiftable", "RewardInvalid" -> 422;
            case "ServiceUnavailable", "EmailNotSent", "InvitationNotSent", "GiftNotSent", "GiftBeingSent" -> 502;
            default -> 400;
        };
        var known = Response.Status.fromStatusCode(status);
        var title = known != null ? known.getReasonPhrase() : "Unprocessable Content";
        var body = new LinkedHashMap<String, Object>(Map.of(
                "title", title, "status", status, "code", problem.code(), "detail", problem.getMessage()));
        return Response.status(status).type("application/problem+json").entity(body).build();
    }
}
