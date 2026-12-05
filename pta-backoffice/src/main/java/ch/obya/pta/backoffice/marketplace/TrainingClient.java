package ch.obya.pta.backoffice.marketplace;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantHeadersFactory;

/** Packs of exercises sold between businesses, as held by pta-training (in the request's business). */
@RegisterRestClient(configKey = "training")
@RegisterClientHeaders(TenantHeadersFactory.class)
@Path("/")
public interface TrainingClient {

    @GET
    @Path("/packs")
    Uni<List<Map<String, Object>>> packs();

    /** The business's programmes; {@code templates}: its templates only. */
    @GET
    @Path("/programs")
    Uni<List<Map<String, Object>>> programs(@RestQuery boolean templates);

    @POST
    @Path("/packs")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> create(Map<String, Object> pack);

    @PUT
    @Path("/packs/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    Uni<Map<String, Object>> change(@RestPath UUID id, Map<String, Object> pack);

    @DELETE
    @Path("/packs/{id}")
    Uni<Void> remove(@RestPath UUID id);

    @GET
    @Path("/packs/sales")
    Uni<List<Map<String, Object>>> sales();

    /** The business's own exercises, of a visibility (FOR_SALE: those a pack may hold). */
    @GET
    @Path("/exercises")
    Uni<List<Map<String, Object>>> exercises(@RestQuery String visibility);

    @GET
    @Path("/marketplace/packs")
    Uni<List<Map<String, Object>>> offers();

    @GET
    @Path("/licences")
    Uni<List<Map<String, Object>>> licences();

    /** Any business's pack, with its seller (the platform's query). */
    @GET
    @Path("/platform/packs/{id}")
    Uni<Map<String, Object>> anyPack(@RestPath UUID id);
}
