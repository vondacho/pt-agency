package ch.obya.pta.www.training;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.Problems;
import ch.obya.pta.www.auth.Participant;

/**
 * The signed-in participant's training programmes in this business (pta-training's): those their coach assigned to
 * them, newest first, with what they need of each exercise (its name, description, steps, pictures and video), never
 * how the library classifies it. Served under {@code /api/me/programs}.
 */
@Path("/me/programs")
@Produces(MediaType.APPLICATION_JSON)
public class ProgramsResource {

    private static final String UNAVAILABLE = "Your programmes are temporarily unavailable.";
    private static final Set<String> PROGRAM = Set.of("id", "title", "notes", "weeks", "start", "sessions", "updatedAt");
    private static final Set<String> EXERCISE = Set.of("id", "name", "description", "instructions", "videoUrl", "pictures");

    @RestClient
    TrainingClient training;

    @Inject
    Participant participant;

    @GET
    public Uni<List<Map<String, Object>>> programs() {
        return followed(participant.requireLinked()).map(l -> l.stream().map(ProgramsResource::forTheClient).toList());
    }

    /** A picture of an exercise of one of their programmes; any other is not theirs to see. */
    @GET
    @Path("/exercises/{exercise}/pictures/{name}")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    public Uni<Response> picture(@RestPath UUID exercise, @RestPath String name) {
        return followed(participant.requireLinked())
                .map(l -> l.stream().anyMatch(p -> exercises(p).containsKey(exercise.toString())))
                .flatMap(theirs -> {
                    if (!theirs) throw Problems.problem(404, "No such picture.");
                    return training.picture(exercise, name);
                })
                .map(r -> Response.ok(r.getEntity(), r.getMediaType())
                        .header("Cache-Control", "private, max-age=3600").header("X-Content-Type-Options", "nosniff").build())
                .onFailure().transform(f -> Problems.relay(f, status -> status == 404 ? "No such picture." : null, UNAVAILABLE));
    }

    private Uni<List<Map<String, Object>>> followed(UUID customer) {
        return training.followed(customer).onFailure().transform(f -> Problems.relay(f, s -> null, UNAVAILABLE));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> exercises(Map<String, Object> view) {
        return view.get("exercises") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    /** The programme and its exercises, reduced to what the client follows them with. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> forTheClient(Map<String, Object> view) {
        var program = new HashMap<String, Object>();
        if (view.get("program") instanceof Map<?, ?> p) {
            ((Map<String, Object>) p).forEach((k, v) -> { if (PROGRAM.contains(k)) program.put(k, v); });
        }
        var exercises = new HashMap<String, Object>();
        exercises(view).forEach((id, e) -> {
            var kept = new HashMap<String, Object>();
            if (e instanceof Map<?, ?> m) ((Map<String, Object>) m).forEach((k, v) -> { if (EXERCISE.contains(k)) kept.put(k, v); });
            exercises.put(id, kept);
        });
        program.put("exercises", exercises);
        return program;
    }
}
