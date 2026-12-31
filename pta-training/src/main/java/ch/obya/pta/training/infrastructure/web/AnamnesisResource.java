package ch.obya.pta.training.infrastructure.web;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.AnamnesisService;
import ch.obya.pta.training.domain.Anamnesis;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Vocabulary;

/**
 * The business's customers' training profiles ({@code X-PTA-Tenant}). Health data: the portals call it for the client
 * themself (pta-www) or the business's coaches (pta-workspace) only.
 */
@Produces(MediaType.APPLICATION_JSON)
@Path("/")
public class AnamnesisResource {

    /** A version of an anamnesis, with what follows from it. */
    public record AnamnesisView(UUID customer, int version, Set<Vocabulary.Goal> goals, Vocabulary.Level level,
                                Integer sessionsPerWeek, Integer minutesPerSession, Set<Vocabulary.Equipment> equipment,
                                Set<Vocabulary.Contraindication> conditions, String injuries,
                                Map<Anamnesis.Question, Boolean> screening, String medications, String notes,
                                Anamnesis.Consent consent, Instant submittedAt, Anamnesis.Review review,
                                boolean doctorFirst, boolean reviewed) {
        static AnamnesisView of(Anamnesis a) {
            return new AnamnesisView(a.customer(), a.version(), a.goals(), a.level(), a.sessionsPerWeek(),
                    a.minutesPerSession(), a.equipment(), a.conditions(), a.injuries(), a.screening(), a.medications(),
                    a.notes(), a.consent(), a.submittedAt(), a.review(), a.doctorFirst(), a.reviewed());
        }
    }

    /**
     * The profile as written (by the client, or completed by a coach).
     *
     * @param consent the client consents now to the processing of their health data (required the first time)
     * @param coach   reviewing: the coach's account; {@code reviewNotes} theirs
     * @param read    reviewing: the profile the coach read; when another is current, the review is refused (409)
     */
    public record AnamnesisInput(Set<Vocabulary.Goal> goals, Vocabulary.Level level, Integer sessionsPerWeek,
                                 Integer minutesPerSession, Set<Vocabulary.Equipment> equipment,
                                 Set<Vocabulary.Contraindication> conditions, String injuries,
                                 Map<Anamnesis.Question, Boolean> screening, String medications, String notes,
                                 boolean consent, String coach, String reviewNotes,
                                 AnamnesisService.Read read) {

        Anamnesis answers(UUID customer) {
            return new Anamnesis(customer, 1, goals, level, sessionsPerWeek, minutesPerSession, equipment, conditions,
                    injuries, screening, medications, notes, new Anamnesis.Consent(Instant.now(), "draft"), Instant.now(), null);
        }
    }

    /** An exercise of the library and how it fits the client: flagged with the conditions of theirs it may not suit. */
    public record FittingView(Exercise exercise, boolean suitable, boolean levelOk, boolean equipmentOk,
                              Set<Vocabulary.Contraindication> flags) {
    }

    @Inject
    AnamnesisService service;

    @GET
    @Path("/customers/{customer}/anamnesis")
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AnamnesisView.class)))
    @APIResponse(responseCode = "404", description = "The client has none yet",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<AnamnesisView> current(@RestPath UUID customer) {
        return service.current(customer).map(AnamnesisView::of);
    }

    /** Every version, the latest first. */
    @GET
    @Path("/customers/{customer}/anamnesis/history")
    public Uni<List<AnamnesisView>> history(@RestPath UUID customer) {
        return service.history(customer).map(l -> l.stream().map(AnamnesisView::of).toList());
    }

    /** The client's answers: a new version, to review. */
    @PUT
    @Path("/customers/{customer}/anamnesis")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AnamnesisView.class)))
    @APIResponse(responseCode = "400", description = "No consent yet, or an answer out of range",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<AnamnesisView> submit(@RestPath UUID customer, AnamnesisInput input) {
        if (input == null) throw new BadRequestException("The anamnesis is required.");
        return service.submit(customer, input.answers(customer), input.consent()).map(AnamnesisView::of);
    }

    /**
     * A coach's review, completing the profile: a new version, reviewed. What it does not mention stays as it was; an
     * empty text clears it.
     */
    @POST
    @Path("/customers/{customer}/anamnesis/review")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AnamnesisView.class)))
    @APIResponse(responseCode = "409", description = "The profile changed since the coach read it",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<AnamnesisView> review(@RestPath UUID customer, AnamnesisInput input) {
        if (input == null || input.coach() == null || input.coach().isBlank()) throw new IllegalArgumentException("A review names its coach.");
        return service.review(customer, new AnamnesisService.Completion(input.goals(), input.level(), input.sessionsPerWeek(),
                input.minutesPerSession(), input.equipment(), input.conditions(), input.injuries(), input.medications(),
                input.notes()), input.coach(), input.reviewNotes(), input.read()).map(AnamnesisView::of);
    }

    /** @param before what the client sent since stays; default: now */
    public record ClosureInput(Instant before) {
    }

    /**
     * The client's account was closed (pta-customer, which may not read what it erases): erases every version sent until
     * then. Asked again, it finds nothing more.
     */
    @POST
    @Path("/customers/{customer}/closure")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(204)
    public Uni<Void> close(@RestPath UUID customer, ClosureInput input) {
        return service.close(customer, input == null || input.before() == null ? Instant.now() : input.before());
    }

    /**
     * The client closed their account long ago (pta-customer, which may not read what it erases): erases their programmes,
     * and their training profile if there still is one. Asked again, it finds nothing more.
     */
    @POST
    @Path("/customers/{customer}/erasure")
    @ResponseStatus(204)
    @APIResponse(responseCode = "204", description = "Forgotten")
    public Uni<Void> forget(@RestPath UUID customer) {
        return service.forget(customer);
    }

    /** Erases every version (consent withdrawn). */
    @DELETE
    @Path("/customers/{customer}/anamnesis")
    @ResponseStatus(204)
    public Uni<Void> erase(@RestPath UUID customer) {
        return service.erase(customer);
    }

    /** The latest versions not reviewed yet, the oldest first. */
    @GET
    @Path("/anamneses/to-review")
    public Uni<List<AnamnesisView>> toReview() {
        return service.toReview().map(l -> l.stream().map(AnamnesisView::of).toList());
    }

    /** The library as it fits the client: suitable exercises first, the others with why. */
    @GET
    @Path("/customers/{customer}/exercises")
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(type = SchemaType.ARRAY, implementation = FittingView.class)))
    @APIResponse(responseCode = "404", description = "The client has no profile to compare it with",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<List<FittingView>> fittings(@RestPath UUID customer) {
        return service.fittings(customer).map(l -> l.stream().map(f -> new FittingView(f.exercise(), f.fit().suitable(),
                f.fit().levelOk(), f.fit().equipmentOk(), f.fit().flags())).toList());
    }
}
