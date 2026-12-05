package ch.obya.pta.www.training;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.Problems;
import ch.obya.pta.www.auth.Participant;

/**
 * The signed-in participant's training profile in this business (their anamnesis, pta-training's): their own only,
 * never another's. They fill it in, consenting to the processing of these health data, change it, or erase it.
 * Served under {@code /api/me/training-profile}; the coach's notes are the coaches'.
 */
@Path("/me/training-profile")
@Produces(MediaType.APPLICATION_JSON)
public class TrainingProfileResource {

    private static final String UNAVAILABLE = "Your training profile is temporarily unavailable.";
    /** What the participant may write; anything else (a coach, a version…) is not theirs to say. */
    private static final Set<String> ANSWERS = Set.of("goals", "level", "sessionsPerWeek", "minutesPerSession",
            "equipment", "conditions", "injuries", "screening", "medications", "notes", "consent");

    @RestClient
    TrainingClient training;

    @Inject
    Participant participant;

    /** Theirs, without the coach's notes; 204 when they have none yet. */
    @GET
    public Uni<Map<String, Object>> profile() {
        var id = participant.requireLinked();
        return training.anamnesis(id)
                .map(TrainingProfileResource::forTheClient)
                .onFailure(TrainingProfileResource::notFound).recoverWithNull()
                .onFailure().transform(f -> Problems.relay(f, s -> null, UNAVAILABLE));
    }

    /** The words the profile is written with (goals, equipment, conditions, health questions…). */
    @GET
    @Path("/vocabulary")
    public Uni<Map<String, List<String>>> vocabulary() {
        return training.vocabulary().onFailure().transform(f -> Problems.relay(f, s -> null, UNAVAILABLE));
    }

    /** Their answers (a new version, for their coach to review); the consent is required the first time. */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, Object>> submit(Map<String, Object> answers, @HeaderParam(Participant.REQUEST_HEADER) String requestHeader) {
        var id = participant.requireLinked(requestHeader);
        if (answers == null) throw Problems.problem(400, "Please answer the questions.");
        var theirs = new HashMap<String, Object>();
        answers.forEach((k, v) -> { if (ANSWERS.contains(k)) theirs.put(k, v); });
        return training.submit(id, theirs).map(TrainingProfileResource::forTheClient)
                .onFailure().transform(TrainingProfileResource::refused);
    }

    /** Erases it, every version: their consent withdrawn. */
    @DELETE
    @ResponseStatus(204)
    public Uni<Void> erase(@HeaderParam(Participant.REQUEST_HEADER) String requestHeader) {
        var id = participant.requireLinked(requestHeader);
        return training.erase(id).onFailure().transform(f -> Problems.relay(f, s -> null, UNAVAILABLE));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> forTheClient(Map<String, Object> anamnesis) {
        var view = new HashMap<>(anamnesis);
        if (view.get("review") instanceof Map<?, ?> review) {
            var reviewed = new HashMap<>((Map<String, Object>) review);
            reviewed.remove("notes");
            reviewed.remove("coach");
            view.put("review", reviewed);
        }
        return view;
    }

    /** pta-training's reason for refusing the answers (consent missing, figures out of range…), else unavailable. */
    private static Throwable refused(Throwable f) {
        if (f instanceof WebApplicationException e && e.getResponse().getStatus() == 400) {
            try {
                var body = e.getResponse().readEntity(Map.class);
                if (body != null && body.get("detail") instanceof String detail) return Problems.problem(400, detail);
            } catch (RuntimeException notAProblem) {
                // no reason given
            }
            return Problems.problem(400, "Please check your answers.");
        }
        return Problems.relay(f, s -> null, UNAVAILABLE);
    }

    private static boolean notFound(Throwable f) {
        return f instanceof WebApplicationException e && e.getResponse().getStatus() == 404;
    }
}
