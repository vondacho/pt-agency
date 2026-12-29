package ch.obya.pta.training.infrastructure.web;

import java.net.URI;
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
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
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

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.application.LibraryService;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Picture;
import ch.obya.pta.training.domain.Vocabulary;

/** The business's exercise library ({@code X-PTA-Tenant}). */
@Path("/exercises")
@Produces(MediaType.APPLICATION_JSON)
public class ExerciseResource {

    /** What a coach writes about an exercise; the author only when creating it. */
    public record ExerciseInput(Map<String, String> name, Map<String, String> description, Map<String, String> instructions,
                                String videoUrl, Vocabulary.Level level, Set<Vocabulary.Muscle> muscles,
                                Set<Vocabulary.Pattern> patterns, Set<Vocabulary.Equipment> equipment,
                                Set<Vocabulary.Goal> goals, Set<Vocabulary.Contraindication> contraindications,
                                Vocabulary.Visibility visibility, String author) {

        Exercise toDraft() {
            return new Exercise(UUID.randomUUID(), name, description, instructions, videoUrl, level, muscles, patterns,
                    equipment, goals, contraindications, visibility, author, List.of(), Instant.now());
        }
    }

    @Inject
    LibraryService library;

    /**
     * The library, by name; filtered by words of its name, a level (at most), the equipment there is (only exercises
     * needing nothing else), a muscle, a goal, a visibility.
     */
    @GET
    public Uni<List<EntryView>> find(@RestQuery String q, @RestQuery Vocabulary.Level level,
                                     @RestQuery List<Vocabulary.Equipment> equipment, @RestQuery Vocabulary.Muscle muscle,
                                     @RestQuery Vocabulary.Goal goal, @RestQuery Vocabulary.Visibility visibility) {
        return library.entries(new ExerciseRepository.Search(q, level,
                equipment == null || equipment.isEmpty() ? null : Set.copyOf(equipment), muscle, goal, visibility))
                .map(l -> l.stream().map(EntryView::of).toList());
    }

    /** One of the library's, its own or one it uses. */
    @GET
    @Path("/{id}")
    public Uni<EntryView> one(@RestPath UUID id) {
        return library.entry(id).map(EntryView::of);
    }

    /**
     * An exercise of the library and whose it is.
     *
     * @param owner      the business whose it is, when used as it shares it (read only); absent: the library's own
     * @param copiedFrom the business it was copied from
     * @param licensed   bought in a pack (it stays in the library)
     */
    public record EntryView(@com.fasterxml.jackson.annotation.JsonUnwrapped Exercise exercise, String owner, String copiedFrom,
                            boolean licensed) {
        static EntryView of(ch.obya.pta.training.application.LibraryService.Entry e) {
            return new EntryView(e.exercise(), e.owner(), e.copiedFrom(), e.licensed());
        }
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "Created",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Exercise.class)))
    @APIResponse(responseCode = "400", description = "Not possible, e.g. without a name",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Exercise> create(ExerciseInput input) {
        if (input == null) throw new BadRequestException("The exercise is required.");
        return library.create(input.toDraft(), input.author());
    }

    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Exercise.class)))
    @APIResponse(responseCode = "409", description = "A pack on offer holds it: it stays for sale",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Exercise> change(@RestPath UUID id, ExerciseInput input) {
        if (input == null) throw new BadRequestException("The exercise is required.");
        return library.change(id, input.toDraft());
    }

    /** Removes one of its own; one it uses, it stops using. */
    @DELETE
    @Path("/{id}")
    @ResponseStatus(204)
    @APIResponse(responseCode = "204", description = "No Content")
    @APIResponse(responseCode = "409", description = "Sold, or in a pack on offer",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Void> remove(@RestPath UUID id) {
        return library.remove(id);
    }

    /** Adds a picture (the request's body: a JPEG, PNG or WebP image of at most 5 MB). */
    @POST
    @Path("/{id}/pictures")
    @Consumes({"image/jpeg", "image/png", "image/webp"})
    @APIResponse(responseCode = "201", description = "Added",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Picture.class)))
    @APIResponse(responseCode = "400", description = "Not such a picture, or one too many",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Response> addPicture(@RestPath UUID id, @HeaderParam("Content-Type") String contentType, byte[] bytes) {
        return library.addPicture(id, contentType, bytes).map(p -> Response
                .created(URI.create("/exercises/%s/pictures/%s".formatted(id, p.name()))).entity(p).build());
    }

    @GET
    @Path("/{id}/pictures/{name}")
    @Produces(MediaType.WILDCARD)  // the portals ask for JSON; its own type is set on the answer
    public Uni<Response> picture(@RestPath UUID id, @RestPath String name) {
        return library.picture(id, name).map(c -> Response.ok(c.bytes(), c.picture().contentType())
                .header("Cache-Control", "public, max-age=86400").header("X-Content-Type-Options", "nosniff").build());
    }

    @DELETE
    @Path("/{id}/pictures/{name}")
    @ResponseStatus(204)
    public Uni<Void> removePicture(@RestPath UUID id, @RestPath String name) {
        return library.removePicture(id, name);
    }

}
