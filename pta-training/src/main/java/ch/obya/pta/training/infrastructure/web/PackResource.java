package ch.obya.pta.training.infrastructure.web;

import ch.obya.pta.training.domain.Purchase;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.PackService;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Licence;
import ch.obya.pta.training.domain.Pack;

/**
 * Packs of exercises sold between businesses: the request's business's packs ({@code /packs}), the packs others
 * publish ({@code /marketplace/packs}, served by {@link MarketplaceResource}), what it holds ({@code /licences}); and any pack for pta-invoicing
 * ({@code /platform/packs/{id}}).
 */
@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class PackResource {

    public record PackInput(Map<String, String> title, Map<String, String> description, List<UUID> exercises,
                            BigDecimal price, String currency, Pack.Status status) {
        Pack toDraft() {
            return new Pack(UUID.randomUUID(), title, description, exercises, price, currency, status, Instant.now());
        }
    }

    /** A pack in the marketplace: its seller, the names and levels of its exercises, whether the business holds it. */
    public record OfferView(@JsonUnwrapped Pack pack, String seller, List<ExerciseSummary> items, boolean held) {
    }

    /** What a buyer sees of an exercise before buying: never its steps, pictures or video. */
    public record ExerciseSummary(UUID id, Map<String, String> name, Map<String, String> description, String level,
                                  java.util.Set<String> muscles, java.util.Set<String> equipment) {
        static ExerciseSummary of(Exercise e) {
            return new ExerciseSummary(e.id(), e.name(), e.description(), e.level().name(),
                    e.muscles().stream().map(Enum::name).collect(java.util.stream.Collectors.toSet()),
                    e.equipment().stream().map(Enum::name).collect(java.util.stream.Collectors.toSet()));
        }
    }

    public record SaleView(String buyer, UUID pack, Map<String, String> title, int exercises, UUID order, Instant at) {
    }

    public record PlatformPackView(@JsonUnwrapped Pack pack, String seller) {
    }

    public record GrantInput(UUID pack, UUID order) {
    }

    public record SoldInput(UUID customer, UUID order) {
    }

    /** A pack a customer bought: its exercises as the library has them now (one removed is left out). */
    public record BoughtView(UUID pack, Map<String, String> title, Map<String, String> description, UUID order, Instant at,
                             List<Exercise> exercises) {
    }

    @Inject
    PackService service;

    @GET
    @Path("/packs")
    public Uni<List<Pack>> packs() {
        return service.packs();
    }

    @GET
    @Path("/packs/{id}")
    public Uni<Pack> pack(@RestPath UUID id) {
        return service.one(id);
    }

    @POST
    @Path("/packs")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<Pack> create(PackInput input) {
        if (input == null) throw new BadRequestException("The pack is required.");
        return service.create(input.toDraft());
    }

    @PUT
    @Path("/packs/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Pack> change(@RestPath UUID id, PackInput input) {
        if (input == null) throw new BadRequestException("The pack is required.");
        return service.change(id, input.toDraft());
    }

    @DELETE
    @Path("/packs/{id}")
    @ResponseStatus(204)
    public Uni<Void> remove(@RestPath UUID id) {
        return service.remove(id);
    }

    /** Who bought the business's packs, the latest first. */
    @GET
    @Path("/packs/sales")
    public Uni<List<SaleView>> sales() {
        return service.sales().map(l -> l.stream().map(s -> new SaleView(s.buyer(), s.licence().pack(), s.licence().title(),
                s.licence().exercises().size(), s.licence().order(), s.licence().at())).toList());
    }

    @GET
    @Path("/licences")
    public Uni<List<Licence>> licences() {
        return service.held();
    }

    /** The pack, paid with the order, held by the request's business (pta-invoicing, once paid): idempotent. */
    @POST
    @Path("/licences")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Licence.class)))
    @APIResponse(responseCode = "422", description = "None of its exercises is left: refused for good, the payment is to be given back",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Licence> grant(GrantInput input) {
        if (input == null || input.pack() == null || input.order() == null) throw new BadRequestException("The pack and its order are required.");
        return service.grant(input.pack(), input.order());
    }

    /** The pack, paid with the order, opened to the customer of the business (pta-invoicing, once paid): idempotent. */
    @POST
    @Path("/packs/{id}/sold")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Purchase.class)))
    @APIResponse(responseCode = "422", description = "None of its exercises is left: refused for good, the payment is to be given back",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Purchase> sold(@RestPath UUID id, SoldInput input) {
        if (input == null || input.customer() == null || input.order() == null) throw new BadRequestException("The customer and the order are required.");
        return service.sold(id, input.customer(), input.order());
    }

    /** The packs the customer bought in the business's shop, the latest first: what they open in their account. */
    @GET
    @Path("/customers/{customer}/packs")
    public Uni<List<BoughtView>> boughtBy(@RestPath UUID customer) {
        return service.boughtBy(customer).map(l -> l.stream().map(h -> new BoughtView(h.purchase().pack(), h.purchase().title(),
                h.purchase().description(), h.purchase().order(), h.purchase().at(), h.exercises())).toList());
    }

    @GET
    @Path("/platform/packs/{id}")
    public Uni<PlatformPackView> anyPack(@RestPath UUID id) {
        return service.anyPack(id).map(o -> new PlatformPackView(o.pack(), o.seller()));
    }
}
