package ch.obya.pta.customer.infrastructure.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.InvitationService;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.InvitationSettings;

/**
 * Invitations of new clients by e-mail. Internal API: who invites, sees or cancels them, and whom the token is from, is
 * the portals' to check. A link's token comes in a body, never in an address: those are logged.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class InvitationResource {

    /** @param obstacle why nobody can invite (DEMO, NO_SESSION, NO_SITE); none when invitations are possible */
    public record SettingsDto(List<UUID> sessions, boolean clientsMayInvite, Integer perClientPerYear,
                              Integer perCoachPerYear, Integer perStaffPerYear, String obstacle) {
        static SettingsDto from(InvitationService.Situation s) {
            return new SettingsDto(s.settings().sessions(), s.settings().clientsMayInvite(), s.settings().perClientPerYear(),
                    s.settings().perCoachPerYear(), s.settings().perStaffPerYear(),
                    s.obstacle() == null ? null : s.obstacle().name());
        }
    }

    public record NewInvitation(String address, String language, Inviter inviter) {
    }

    /** @param address none once forgotten */
    public record InvitationDto(UUID id, String address, Inviter inviter, String language, Instant sentAt,
                                Instant expiresAt, String state, UUID customer, String customerName, UUID session, boolean passGiven) {
        static InvitationDto from(InvitationService.Followed f) {
            var i = f.invitation();
            var person = f.customer() == null ? null : f.customer().state().person();
            return new InvitationDto(i.id(), i.address(), i.inviter(), i.language(), i.sentAt(), i.expiresAt(),
                    i.state(Instant.now()).name(), i.usedBy(),
                    person == null ? null : person.firstName().content() + " " + person.lastName().content(),
                    i.session(), i.passGiven());
        }
    }

    public record Token(String token) {
    }

    /** @param registering the customer registers right now (see {@link InvitationService#accept}) */
    public record Acceptance(String token, UUID customer, UUID session, boolean registering) {
    }

    /** @param left none: no limit */
    public record Left(Integer left) {
    }

    @Inject
    InvitationService service;

    @GET
    @Path("invitation-settings")
    public Uni<SettingsDto> settings() {
        return service.situation().map(SettingsDto::from);
    }

    @PUT
    @Path("invitation-settings")
    public Uni<SettingsDto> decide(SettingsDto input) {
        if (input == null) throw new BadRequestException("the settings are required");
        var perYear = input.perClientPerYear() == null ? InvitationSettings.DEFAULT.perClientPerYear() : input.perClientPerYear();
        return service.decide(new InvitationSettings(input.sessions(), input.clientsMayInvite(), perYear,
                input.perCoachPerYear(), input.perStaffPerYear())).map(SettingsDto::from);
    }

    /** The invitations sent, the latest first; {@code inviter}: only theirs. */
    @GET
    @Path("invitations")
    public Uni<List<InvitationDto>> sent(@RestQuery String inviter) {
        return service.sent(blankToNull(inviter)).map(l -> l.stream().map(InvitationDto::from).toList());
    }

    /** How many a client may still send this year. */
    @GET
    @Path("invitations/left/{customer}")
    public Uni<Left> left(@RestPath UUID customer) {
        return service.left(Inviter.Kind.CUSTOMER, customer.toString()).map(Left::new);
    }

    /** How many more people {@code inviter}, an account inviting as {@code kind}, may invite this year; none: no limit. */
    @GET
    @Path("invitations/left")
    public Uni<Left> left(@RestQuery Inviter.Kind kind, @RestQuery String inviter) {
        if (kind == null || blankToNull(inviter) == null) throw new BadRequestException("kind and inviter are required");
        return service.left(kind, inviter).map(Left::new);
    }

    /** Sends an invitation (201); for who works for the business, it replaces an open one to the same address. */
    @POST
    @Path("invitations")
    @ResponseStatus(201)
    @APIResponseSchema(value = InvitationDto.class, responseCode = "201", responseDescription = "Sent")
    @APIResponse(responseCode = "409", description = "This address cannot be invited",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<InvitationDto> invite(NewInvitation input) {
        if (input == null || input.inviter() == null || input.inviter().kind() == null || input.inviter().id() == null) {
            throw new BadRequestException("address and inviter (kind, id) are required");
        }
        if (input.inviter().customer()) uuid(input.inviter().id());
        else if (input.inviter().name() == null || input.inviter().name().isBlank()) throw new BadRequestException("the inviter's name is required");
        return service.invite(input.address(), input.language(), input.inviter())
                .map(i -> InvitationDto.from(new InvitationService.Followed(i, null)));
    }

    /** Cancels it: its link no longer works. {@code inviter}: only if theirs. */
    @DELETE
    @Path("invitations/{id}")
    public Uni<Void> cancel(@RestPath UUID id, @RestQuery String inviter) {
        return service.cancel(id, blankToNull(inviter)).replaceWithVoid();
    }

    /** What a link offers; 404 when the business sent none with this token. */
    @POST
    @Path("invitations/lookup")
    public Uni<InvitationService.Offer> lookUp(Token input) {
        return service.lookUp(input == null ? null : input.token());
    }

    /** A customer uses a link and gets their free pass; the same customer may ask again, for one pass. */
    @POST
    @Path("invitations/acceptance")
    public Uni<InvitationDto> accept(Acceptance input) {
        if (input == null || input.customer() == null || input.session() == null) {
            throw new BadRequestException("token, customer and session are required");
        }
        return service.accept(input.token(), new CustomerId(input.customer()), input.session(), input.registering())
                .map(i -> InvitationDto.from(new InvitationService.Followed(i, null)));
    }

    private static void uuid(String id) {
        try {
            UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("not a customer's id: " + id);
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
