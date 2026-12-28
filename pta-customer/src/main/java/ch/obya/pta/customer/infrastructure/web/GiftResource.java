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

import ch.obya.pta.customer.application.GiftService;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.vo.CustomerId;

/**
 * Passes and subscriptions offered by e-mail. Internal API: who offers, sees or cancels them (OWNER: free) is the
 * portals' to check, and that one is paid, pta-invoicing's. A link's token comes in a body, never in an address: those
 * are logged.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/gifts")
public class GiftResource {

    /** @param obstacle why nobody can offer (DEMO, NO_SITE); none when gifts are possible */
    public record Availability(String obstacle) {
    }

    public record NewGift(String address, String language, String message, UUID article, Inviter giver) {
    }

    /**
     * @param address none once forgotten
     * @param mailed  whether the mail server took the last e-mail
     * @param resends how many times it can be sent again
     * @param payment the order it was paid with; none: free, or not paid yet
     */
    public record GiftDto(UUID id, String address, Inviter giver, String language, Gift.Item item, Instant createdAt,
                          Instant sentAt, Instant expiresAt, String state, boolean mailed, int resends, String payment,
                          UUID customer, String customerName) {
        static GiftDto from(Gift g) {
            return from(new GiftService.Followed(g, null));
        }

        static GiftDto from(GiftService.Followed f) {
            var g = f.gift();
            var person = f.customer() == null ? null : f.customer().state().person();
            return new GiftDto(g.id(), g.address(), g.giver(), g.language(), g.item(), g.createdAt(), g.sentAt(), g.expiresAt(),
                    g.state(Instant.now()).name(), g.mailed(), Math.max(0, Gift.MOST_SENDS - g.sends()), g.payment(), g.usedBy(),
                    person == null ? null : person.firstName().content() + " " + person.lastName().content());
        }
    }

    public record Token(String token) {
    }

    public record Acceptance(String token, UUID customer) {
    }

    /** @param address another one; none: the same */
    public record Again(String address) {
    }

    @Inject
    GiftService service;

    @GET
    @Path("availability")
    public Uni<Availability> availability() {
        return service.obstacle().map(o -> new Availability(o == null ? null : o.name()));
    }

    /** The gifts, the latest first; {@code giver}: only theirs. */
    @GET
    public Uni<List<GiftDto>> offered(@RestQuery String giver) {
        return service.offered(blankToNull(giver)).map(l -> l.stream().map(GiftDto::from).toList());
    }

    @GET
    @Path("{id}")
    public Uni<GiftDto> one(@RestPath UUID id) {
        return service.one(id).map(GiftDto::from);
    }

    /** Offers a pass or a subscription (201): sent at once for the owner, once paid for anyone else. */
    @POST
    @ResponseStatus(201)
    @APIResponseSchema(value = GiftDto.class, responseCode = "201", responseDescription = "Offered")
    @APIResponse(responseCode = "400", description = "Not an e-mail address, or a message too long or with a link",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<GiftDto> offer(NewGift input) {
        if (input == null || input.article() == null || input.giver() == null || input.giver().kind() == null || input.giver().id() == null) {
            throw new BadRequestException("address, article and giver (kind, id) are required");
        }
        if (input.giver().customer()) uuid(input.giver().id());
        else if (blankToNull(input.giver().name()) == null) throw new BadRequestException("the giver's name is required");
        return service.offer(input.address(), input.language(), input.message(), input.article(), input.giver()).map(GiftDto::from);
    }

    /** It was paid with the order {@code payment}: its link leaves. Idempotent. */
    @PUT
    @Path("{id}/payment/{payment}")
    @APIResponseSchema(value = GiftDto.class, responseCode = "200", responseDescription = "OK")
    @APIResponse(responseCode = "409", description = "Cancelled, or paid with another order",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<GiftDto> paid(@RestPath UUID id, @RestPath String payment) {
        return service.paid(id, payment).map(GiftDto::from);
    }

    /** Sends another link, in place of the former. {@code giver}: only if theirs. */
    @POST
    @Path("{id}/resend")
    public Uni<GiftDto> sendAgain(@RestPath UUID id, @RestQuery String giver, Again input) {
        return service.sendAgain(id, input == null ? null : input.address(), blankToNull(giver)).map(GiftDto::from);
    }

    /** Cancels it while it is not used: its link no longer works. {@code giver}: only if theirs. */
    @DELETE
    @Path("{id}")
    @APIResponse(responseCode = "204", description = "Cancelled")
    @APIResponse(responseCode = "409", description = "Used or expired, or paid and asked by its giver",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Void> cancel(@RestPath UUID id, @RestQuery String giver) {
        return service.cancel(id, blankToNull(giver)).replaceWithVoid();
    }

    /** What a link gives; 404 when the business sent none with this token. */
    @POST
    @Path("lookup")
    public Uni<GiftService.Offer> lookUp(Token input) {
        return service.lookUp(input == null ? null : input.token());
    }

    /** A customer uses a link and gets the subscription; the same customer may ask again, for one subscription. */
    @POST
    @Path("acceptance")
    public Uni<GiftDto> accept(Acceptance input) {
        if (input == null || input.customer() == null) throw new BadRequestException("token and customer are required");
        return service.accept(input.token(), new CustomerId(input.customer())).map(GiftDto::from);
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
