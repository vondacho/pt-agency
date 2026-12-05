package ch.obya.pta.www.training;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestResponse;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantHeadersFactory;

/** A participant's training profile and programmes, as held by pta-training (in the request's business). */
@RegisterRestClient(configKey = "training")
@RegisterClientHeaders(TenantHeadersFactory.class)
@Path("/")
public interface TrainingClient {

    @GET
    @Path("/customers/{customer}/anamnesis")
    Uni<Map<String, Object>> anamnesis(@RestPath UUID customer);

    @PUT
    @Path("/customers/{customer}/anamnesis")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> submit(@RestPath UUID customer, Map<String, Object> answers);

    @DELETE
    @Path("/customers/{customer}/anamnesis")
    Uni<Void> erase(@RestPath UUID customer);

    /** The programmes the customer follows (assigned), with the exercises they name. */
    @GET
    @Path("/customers/{customer}/programs/followed")
    Uni<List<Map<String, Object>>> followed(@RestPath UUID customer);

    @GET
    @Path("/exercises/{id}/pictures/{name}")
    @Produces({"image/jpeg", "image/png", "image/webp"})
    Uni<RestResponse<byte[]>> picture(@RestPath UUID id, @RestPath String name);

    @GET
    @Path("/platform/vocabulary")
    Uni<Map<String, List<String>>> vocabulary();
}
