package ch.obya.pta.workspace.library;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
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
 * The exercises other businesses share (pta-training's marketplace), for the request's business's coaches: each with
 * the name of the business sharing it; used as it is, or copied as the business's own by the signed-in coach.
 */
@Path("/marketplace")
@Produces(MediaType.APPLICATION_JSON)
public class MarketplaceResource {

    private static final String UNAVAILABLE = "The marketplace is temporarily unavailable.";

    @Inject
    @RestClient
    TrainingClient training;

    @Inject
    Coach coach;

    @Inject
    BusinessNames names;

    @GET
    public Uni<List<Map<String, Object>>> offers(@RestQuery String q, @RestQuery String level, @RestQuery List<String> equipment,
                                                 @RestQuery String muscle, @RestQuery String goal) {
        return relay(training.marketplace(blank(q), blank(level), equipment == null || equipment.isEmpty() ? null : equipment,
                blank(muscle), blank(goal))).flatMap(names::named);
    }

    @POST
    @Path("/{id}/use")
    public Uni<Map<String, Object>> use(@RestPath UUID id) {
        return relay(training.use(id)).flatMap(names::named);
    }

    @POST
    @Path("/{id}/copy")
    @ResponseStatus(201)
    public Uni<Map<String, Object>> copy(@RestPath UUID id) {
        var author = coach.account().orElseThrow(() -> Problems.problem(401, "Sign in first."));
        return relay(training.copy(id, Map.of("author", author))).flatMap(names::named);
    }

    @GET
    @Path("/{id}/pictures/{name}")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    public Uni<Response> picture(@RestPath UUID id, @RestPath String name) {
        return relay(training.sharedPicture(id, name)).map(r -> Response.ok(r.getEntity(), r.getMediaType())
                .header("Cache-Control", "private, max-age=86400").header("X-Content-Type-Options", "nosniff").build());
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static <T> Uni<T> relay(Uni<T> call) {
        return call.onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }
}
