package ch.obya.pta.workspace.library;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;
import org.jboss.resteasy.reactive.RestResponse;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantHeadersFactory;

/**
 * The business's exercise library, as held by pta-training (in the request's business). Exercises go through as
 * pta-training writes them: the workspace only names their author.
 */
@RegisterRestClient(configKey = "training")
@RegisterClientHeaders(TenantHeadersFactory.class)
@Path("/")
public interface TrainingClient {

    @GET
    @Path("/exercises")
    Uni<List<Map<String, Object>>> exercises(@RestQuery String q, @RestQuery String level, @RestQuery List<String> equipment,
                                             @RestQuery String muscle, @RestQuery String goal, @RestQuery String visibility);

    // the marketplace: what other businesses share, for the request's business

    @GET
    @Path("/marketplace")
    Uni<List<Map<String, Object>>> marketplace(@RestQuery String q, @RestQuery String level, @RestQuery List<String> equipment,
                                               @RestQuery String muscle, @RestQuery String goal);

    @POST
    @Path("/marketplace/{id}/use")
    Uni<Map<String, Object>> use(@RestPath UUID id);

    @POST
    @Path("/marketplace/{id}/copy")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> copy(@RestPath UUID id, Map<String, Object> copy);

    @GET
    @Path("/marketplace/{id}/pictures/{name}")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    Uni<RestResponse<byte[]>> sharedPicture(@RestPath UUID id, @RestPath String name);

    @GET
    @Path("/exercises/{id}")
    Uni<Map<String, Object>> exercise(@RestPath UUID id);

    @POST
    @Path("/exercises")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> create(Map<String, Object> exercise);

    @PUT
    @Path("/exercises/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> change(@RestPath UUID id, Map<String, Object> exercise);

    @DELETE
    @Path("/exercises/{id}")
    Uni<Void> remove(@RestPath UUID id);

    @POST
    @Path("/exercises/{id}/pictures")
    @Consumes({"image/jpeg", "image/png", "image/webp"})
    Uni<Map<String, Object>> addPicture(@RestPath UUID id, @HeaderParam("Content-Type") String contentType, byte[] bytes);

    @GET
    @Path("/exercises/{id}/pictures/{name}")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    Uni<RestResponse<byte[]>> picture(@RestPath UUID id, @RestPath String name);

    @DELETE
    @Path("/exercises/{id}/pictures/{name}")
    Uni<Void> removePicture(@RestPath UUID id, @RestPath String name);

    // clients' training profiles (health data), in the business named

    @GET
    @Path("/anamneses/to-review")
    Uni<List<Map<String, Object>>> toReview(@HeaderParam(TenantContext.HEADER) String business);

    @GET
    @Path("/customers/{customer}/anamnesis")
    Uni<Map<String, Object>> anamnesis(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID customer);

    @GET
    @Path("/customers/{customer}/anamnesis/history")
    Uni<List<Map<String, Object>>> history(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID customer);

    @POST
    @Path("/customers/{customer}/anamnesis/review")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> review(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID customer, Map<String, Object> review);

    @GET
    @Path("/customers/{customer}/exercises")
    Uni<List<Map<String, Object>>> fittings(@HeaderParam(TenantContext.HEADER) String business, @RestPath UUID customer);

    // programmes, in the request's business

    @GET
    @Path("/programs")
    Uni<List<Map<String, Object>>> programs(@RestQuery UUID customer, @RestQuery Boolean templates, @RestQuery String status);

    @GET
    @Path("/programs/{id}")
    Uni<Map<String, Object>> program(@RestPath UUID id);

    @POST
    @Path("/programs")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> createProgram(Map<String, Object> program);

    @PUT
    @Path("/programs/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> changeProgram(@RestPath UUID id, Map<String, Object> program);

    @POST
    @Path("/programs/{id}/copy")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> copyProgram(@RestPath UUID id, Map<String, Object> copy);

    @DELETE
    @Path("/programs/{id}")
    Uni<Void> removeProgram(@RestPath UUID id);

    @GET
    @Path("/platform/vocabulary")
    Uni<Map<String, List<String>>> vocabulary();
}
