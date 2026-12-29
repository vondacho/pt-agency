package ch.obya.pta.training.infrastructure.web;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.application.MarketplaceService;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Vocabulary;

/** The exercises other businesses share, for the request's business ({@code X-PTA-Tenant}). */
@Path("/marketplace")
@Produces(MediaType.APPLICATION_JSON)
public class MarketplaceResource {

    /** A shared exercise, with its owner and whether the business already uses it or holds a copy of it. */
    public record OfferView(@JsonUnwrapped Exercise exercise, String owner, boolean used, boolean copied) {
        static OfferView of(MarketplaceService.Offer o) {
            return new OfferView(o.exercise(), o.owner(), o.used(), o.copied());
        }
    }

    public record CopyInput(String author) {
    }

    @Inject
    MarketplaceService marketplace;

    @Inject
    ch.obya.pta.training.application.PackService packs;

    /** The packs other businesses publish, with what they hold and whether the business holds them already. */
    @GET
    @Path("/packs")
    public Uni<List<PackResource.OfferView>> packs() {
        return packs.offers().map(l -> l.stream().map(o -> new PackResource.OfferView(o.pack(), o.seller(),
                o.exercises().stream().map(PackResource.ExerciseSummary::of).toList(), o.held())).toList());
    }

    @GET
    public Uni<List<OfferView>> offers(@RestQuery String q, @RestQuery Vocabulary.Level level,
                                       @RestQuery List<Vocabulary.Equipment> equipment, @RestQuery Vocabulary.Muscle muscle,
                                       @RestQuery Vocabulary.Goal goal) {
        return marketplace.offers(new ExerciseRepository.Search(q, level,
                        equipment == null || equipment.isEmpty() ? null : Set.copyOf(equipment), muscle, goal, null))
                .map(l -> l.stream().map(OfferView::of).toList());
    }

    /** Uses it as it is, in the library. */
    @POST
    @Path("/{id}/use")
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ExerciseResource.EntryView.class)))
    @APIResponse(responseCode = "404", description = "No longer shared",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<ExerciseResource.EntryView> use(@RestPath UUID id) {
        return marketplace.use(id).map(ExerciseResource.EntryView::of);
    }

    /** Copies it, pictures included, as the library's own (private), by the coach {@code author}. */
    @POST
    @Path("/{id}/copy")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "Copied",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ExerciseResource.EntryView.class)))
    @APIResponse(responseCode = "404", description = "No longer shared",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<ExerciseResource.EntryView> copy(@RestPath UUID id, CopyInput input) {
        return marketplace.copy(id, input == null ? null : input.author()).map(ExerciseResource.EntryView::of);
    }

    @GET
    @Path("/{id}/pictures/{name}")
    @Produces(MediaType.WILDCARD)  // the portals ask for JSON; its own type is set on the answer
    public Uni<Response> picture(@RestPath UUID id, @RestPath String name) {
        return marketplace.picture(id, name).map(c -> Response.ok(c.bytes(), c.picture().contentType())
                .header("Cache-Control", "public, max-age=86400").header("X-Content-Type-Options", "nosniff").build());
    }
}
