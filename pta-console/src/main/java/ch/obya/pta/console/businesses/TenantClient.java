package ch.obya.pta.console.businesses;

import java.util.List;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;

import com.fasterxml.jackson.databind.node.ObjectNode;

import io.smallrye.mutiny.Uni;

/** pta-tenant, the platform's registry of businesses: kept as its JSON, so that what the console does not edit (the brand) stays. */
@RegisterRestClient(configKey = "tenant")
@Path("/tenants")
public interface TenantClient {

    @GET
    Uni<List<ObjectNode>> all();

    @GET
    @Path("{id}")
    Uni<ObjectNode> one(@RestPath String id);

    /** Creates or replaces the business; 409 when a host is another business's, 400 when not valid. */
    @PUT
    @Path("{id}")
    Uni<ObjectNode> put(@RestPath String id, ObjectNode tenant);
}
