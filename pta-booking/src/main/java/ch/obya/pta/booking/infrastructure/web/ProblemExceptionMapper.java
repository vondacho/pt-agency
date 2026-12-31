package ch.obya.pta.booking.infrastructure.web;

import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import ch.obya.pta.booking.application.InstructorBusy;
import ch.obya.pta.common.domain.util.Problem;

/**
 * Maps failures to HTTP problem documents. The {@code code} member lets clients react to a specific problem.
 */
public class ProblemExceptionMapper {

    @ServerExceptionMapper
    public Response map(Problem.Exception problem) {
        var status = switch (problem.code()) {
            case "EntityNotFound", "NoSession", "NoBooking", "NoSessionForBooking" -> 404;
            case "NoActiveSubscription", "FreePassReserved", "SubscriptionStillNotActive", "SubscriptionNoMoreActive", "CancellationClosed",
                 "NotAnAppointment", "FormatNotOffered", "TooManyPeople", "AddressNeeded", "OutsideHomeArea", "VenueNeeded",
                 "NoAvailability", "AttendanceTooEarly", "NotSeated" -> 422;
            case "AccountClosed", "SessionQuotaReached", "SubscriptionQuotaReached", "ConcurrentModification", "QuotaBelowBookings", "SlotNotFree", "NotAHold", "BeingPaid", "AccountTaken", "InstructorHasAccount",
                 "NotEnoughEquipment", "EquipmentHasHistory", "EquipmentBusy", "EquipmentReportSettled" -> 409;
            case "ServiceUnavailable" -> 502;
            default -> 400;
        };
        return problem(status, problem.code(), problem.getMessage());
    }

    /** The sessions the instructor already leads come with it ({@code clashes}), for staff to decide. */
    @ServerExceptionMapper
    public Response map(InstructorBusy busy) {
        var body = body(409, "InstructorBusy", busy.getMessage());
        body.put("clashes", busy.clashes().stream().map(s -> Map.of("id", s.id().id().toString(), "title", s.state().title(),
                "day", s.state().slot().dow().toString(), "start", s.state().slot().start().toString(),
                "stop", s.state().slot().stop().toString())).toList());
        return Response.status(409).type("application/problem+json").entity(body).build();
    }

    private static Response problem(int status, String code, String detail) {
        return Response.status(status).type("application/problem+json").entity(body(status, code, detail)).build();
    }

    private static LinkedHashMap<String, Object> body(int status, String code, String detail) {
        var known = Response.Status.fromStatusCode(status);
        var title = known != null ? known.getReasonPhrase() : status == 422 ? "Unprocessable Content" : "Error";
        return new LinkedHashMap<>(Map.of("title", title, "status", status, "code", code, "detail", detail));
    }
}
