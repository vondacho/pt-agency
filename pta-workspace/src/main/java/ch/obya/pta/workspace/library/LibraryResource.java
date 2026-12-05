package ch.obya.pta.workspace.library;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;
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

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.Problems;
import ch.obya.pta.workspace.agenda.Coach;

/**
 * The exercise library of the request's business, for its coaches: they search it, write exercises (as their author),
 * illustrate them with pictures and link their video.
 */
@Path("/library")
@Produces(MediaType.APPLICATION_JSON)
public class LibraryResource {

    private static final String UNAVAILABLE = "The library is temporarily unavailable.";

    @Inject
    @RestClient
    TrainingClient training;

    @Inject
    Coach coach;

    @Inject
    BusinessNames names;

    /** The words exercises are described with. */
    @GET
    @Path("/vocabulary")
    public Uni<Map<String, List<String>>> vocabulary() {
        return relay(training.vocabulary());
    }

    @GET
    @Path("/exercises")
    public Uni<List<Map<String, Object>>> exercises(@RestQuery String q, @RestQuery String level,
                                                    @RestQuery List<String> equipment, @RestQuery String muscle,
                                                    @RestQuery String goal, @RestQuery String visibility) {
        return relay(training.exercises(blank(q), blank(level), equipment == null || equipment.isEmpty() ? null : equipment,
                blank(muscle), blank(goal), blank(visibility))).flatMap(names::named);
    }

    @GET
    @Path("/exercises/{id}")
    public Uni<Map<String, Object>> exercise(@RestPath UUID id) {
        return relay(training.exercise(id)).flatMap(names::named);
    }

    /** A new exercise, by the signed-in coach. */
    @POST
    @Path("/exercises")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<Map<String, Object>> create(Map<String, Object> exercise) {
        if (exercise == null) throw Problems.problem(400, "The exercise is required.");
        var written = new HashMap<>(exercise);
        written.put("author", coach.account().orElseThrow(() -> Problems.problem(401, "Sign in first.")));
        return relay(training.create(written));
    }

    @PUT
    @Path("/exercises/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, Object>> change(@RestPath UUID id, Map<String, Object> exercise) {
        if (exercise == null) throw Problems.problem(400, "The exercise is required.");
        return relay(training.change(id, exercise));
    }

    @DELETE
    @Path("/exercises/{id}")
    @ResponseStatus(204)
    public Uni<Void> remove(@RestPath UUID id) {
        return relay(training.remove(id));
    }

    @POST
    @Path("/exercises/{id}/pictures")
    @Consumes({"image/jpeg", "image/png", "image/webp"})
    @ResponseStatus(201)
    public Uni<Map<String, Object>> addPicture(@RestPath UUID id, @HeaderParam("Content-Type") String contentType, byte[] bytes) {
        return relay(training.addPicture(id, contentType, bytes));
    }

    @GET
    @Path("/exercises/{id}/pictures/{name}")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    public Uni<Response> picture(@RestPath UUID id, @RestPath String name) {
        return relay(training.picture(id, name)).map(r -> Response.ok(r.getEntity(), r.getMediaType())
                .header("Cache-Control", "private, max-age=86400").header("X-Content-Type-Options", "nosniff").build());
    }

    @DELETE
    @Path("/exercises/{id}/pictures/{name}")
    @ResponseStatus(204)
    public Uni<Void> removePicture(@RestPath UUID id, @RestPath String name) {
        return relay(training.removePicture(id, name));
    }

    private static <T> Uni<T> relay(Uni<T> call) {
        return call.onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
