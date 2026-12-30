package ch.obya.pta.customer.infrastructure.web;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.CustomerService;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.infrastructure.web.SubscriptionRequestResource.SubscriptionRequestDto;

/**
 * Subscriptions bought online (pta-invoicing): checked before the payment, recorded once paid.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/customers/{id}/purchases")
public class PurchaseResource {

    /** @param from first day of the subscription (default today) */
    public record Purchase(UUID articleId, LocalDate from) {
    }

    /**
     * @param possible   false when the subscription would overlap one the customer holds for the same article, or the
     *                   article is a trial and the customer no newcomer
     * @param heldUntil  the last day of that overlapped subscription
     * @param reason     OVERLAP, TRIAL_TAKEN or ACCOUNT_CLOSED when not possible
     */
    public record Eligibility(boolean possible, LocalDate heldUntil, String reason) {
    }

    /** @param newcomer never a customer of the business: may take its trial */
    public record Newcomer(boolean newcomer) {
    }

    @Inject
    CustomerService service;

    /** Whether the customer can buy the article from {@code from}: checked before taking the payment. */
    @GET
    @Path("/eligibility")
    public Uni<Eligibility> eligibility(@RestPath UUID id, @RestQuery UUID article, @RestQuery LocalDate from) {
        if (article == null) {
            throw new BadRequestException("article is required");
        }
        return service.checkPurchase(new CustomerId(id), new ArticleId(article), from)
                .map(c -> new Eligibility(c.possible(), c.heldUntil(), c.reason()));
    }

    /** Whether the customer has never been a customer of the business, i.e. may take its trial. */
    @GET
    @Path("/newcomer")
    public Uni<Newcomer> newcomer(@RestPath UUID id) {
        return service.newcomer(new CustomerId(id)).map(Newcomer::new);
    }

    /**
     * Records the subscription bought with the payment {@code payment}: idempotent, the payment provider may
     * notify a payment more than once.
     */
    @PUT
    @Path("/{payment}")
    @APIResponseSchema(value = SubscriptionRequestDto.class, responseCode = "200", responseDescription = "OK")
    @APIResponse(responseCode = "404", description = "No such client",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "409", description = "They hold it already, or the trial is not for them",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "422", description = "No such article",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<SubscriptionRequestDto> purchase(@RestPath UUID id, @RestPath String payment, Purchase input) {
        if (input == null || input.articleId() == null) {
            throw new BadRequestException("articleId is required");
        }
        return service.purchase(new CustomerId(id), new ArticleId(input.articleId()), input.from(), payment)
                .map(SubscriptionRequestDto::from);
    }
}
