package ch.obya.pta.customer.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.ClosureService;
import ch.obya.pta.customer.application.ClosureService.Situation;
import ch.obya.pta.customer.domain.vo.Closure;
import ch.obya.pta.customer.domain.vo.CustomerId;

/** A client's account in the business: closed by the client or the owner, and opened again. */
@Produces({"application/json", "application/problem+json"})
@Path("/customers/{id}/closure")
public class ClosureResource {

    /**
     * @param closed        whether the account is closed
     * @param at            since when; absent while it is open
     * @param by            who closed it; absent while it is open
     * @param settled       pta-booking and pta-training did their part, and the client was told; until then, asked each minute
     * @param sessions      the sessions cancelled, or that closing would cancel; absent when pta-booking does not say
     * @param subscriptions those of no use while it is closed
     * @param invitations   how many they sent whose link closing would stop
     * @param keptUntil     the day their name and contact details are erased, if it is closed until then
     */
    public record ClosureDto(boolean closed, Instant at, Closure.By by, boolean settled, List<Closure.Lost> sessions,
                             List<SubscriptionDto> subscriptions, int invitations, LocalDate keptUntil) {
        static ClosureDto from(Situation s) {
            var c = s.closure();
            return new ClosureDto(c != null, c == null ? null : c.at(), c == null ? null : c.by(), c != null && c.settled(), s.sessions(),
                    s.subscriptions().stream().map(SubscriptionDto::from).toList(), s.invitations(), s.keptUntil());
        }
    }

    public record ClosureInput(Closure.By by) {
    }

    @Inject
    ClosureService service;

    /** What closing the account would cost the client; once closed, what it did. */
    @GET
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ClosureDto.class)))
    @APIResponse(responseCode = "404", description = "No such client",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<ClosureDto> situation(@RestPath CustomerId id) {
        return service.situation(id).map(ClosureDto::from);
    }

    /**
     * Closes the account at once; the bookings to come are cancelled and the health answers erased, now or as soon as
     * the services in charge answer. Closed already: nothing changes.
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "Closed",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ClosureDto.class)))
    @APIResponse(responseCode = "404", description = "No such client",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<ClosureDto> close(@RestPath CustomerId id, ClosureInput input) {
        if (input == null || input.by() == null) throw new BadRequestException("by is required: CLIENT or OWNER");
        return service.close(id, input.by()).map(ClosureDto::from);
    }

    /** Opens the account again: what is still valid is of use again, what was cancelled or erased does not come back. */
    @DELETE
    @ResponseStatus(204)
    @APIResponse(responseCode = "204", description = "Open")
    @APIResponse(responseCode = "409", description = "The owner closed it: only the owner opens it again",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Void> reopen(@RestPath CustomerId id, @RestQuery Closure.By by) {
        if (by == null) throw new BadRequestException("by is required: CLIENT or OWNER");
        return service.reopen(id, by);
    }
}
