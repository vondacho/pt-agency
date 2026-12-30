package ch.obya.pta.tenant.infrastructure.web;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.tenant.application.TenantRegistry;
import ch.obya.pta.tenant.domain.Asset;
import ch.obya.pta.tenant.domain.Tenant;

/**
 * The platform's registry of businesses. The portals find theirs by host ({@code /tenants/by-host/{host}}) and serve
 * its brand files; the platform's operator registers and changes them. An internal API, as the other services'.
 */
@Path("/tenants")
@Produces(MediaType.APPLICATION_JSON)
public class TenantResource {

    @Inject
    TenantRegistry registry;

    @Inject
    ObjectMapper json;

    @GET
    public Uni<List<Tenant>> all() {
        return registry.all();
    }

    @GET
    @Path("{id}")
    @APIResponseSchema(value = Tenant.class, responseCode = "200", responseDescription = "OK")
    @APIResponse(responseCode = "404", description = "No such business",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Tenant> one(@RestPath String id) {
        return registry.one(id).onItem().ifNull().failWith(() -> unknown(id));
    }

    /** The tenant whose {@code portal} (default WWW) answers at {@code host}; a port is ignored. */
    @GET
    @Path("by-host/{host}")
    @APIResponseSchema(value = Tenant.class, responseCode = "200", responseDescription = "OK")
    @APIResponse(responseCode = "404", description = "No business's portal there",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Tenant> byHost(@RestPath String host, @RestQuery Tenant.Portal portal) {
        var p = portal == null ? Tenant.Portal.WWW : portal;
        return registry.byHost(host, p)
                .onItem().ifNull().failWith(() -> new NotFoundException("No business's %s portal at %s".formatted(p, host)));
    }

    /**
     * Registers (201) or changes (200) the tenant; 409 when another's portal answers at one of its hosts, or when a demo
     * business would become a real one (or the reverse); 412 when sent with a version it is no longer at.
     */
    @PUT
    @Path("{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponseSchema(value = Tenant.class, responseCode = "200", responseDescription = "Changed")
    @APIResponse(responseCode = "201", description = "Registered",
            content = @Content(mediaType = MediaType.APPLICATION_JSON, schema = @Schema(implementation = Tenant.class)))
    @APIResponse(responseCode = "409", description = "A host is another business's, or a demo business would become a real one or the reverse",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "412", description = "Changed since the version sent: read it again",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Response> save(@RestPath String id, ObjectNode input) throws JacksonException {
        if (input == null) throw new IllegalArgumentException("the tenant is required");
        if (input.hasNonNull("id") && !input.get("id").asText().equals(id)) throw new IllegalArgumentException("a tenant's id cannot change");
        // read here, the id from the path: the tenant's own checks then answer why it is refused
        var tenant = json.treeToValue(input.put("id", id), Tenant.class);
        // not said: stays what it is
        var demo = input.hasNonNull("demo") ? tenant.demo() : null;
        return registry.save(tenant, demo).map(saved -> Response.status(saved.created() ? 201 : 200).entity(saved.tenant()).build());
    }

    @GET
    @Path("{id}/assets")
    public Uni<List<Asset>> assets(@RestPath String id) {
        return registry.one(id).onItem().ifNull().failWith(() -> unknown(id)).flatMap(t -> registry.assets(id));
    }

    @GET
    @Path("{id}/assets/{name}")
    @Produces(MediaType.WILDCARD)
    public Uni<Response> asset(@RestPath String id, @RestPath String name) {
        return registry.asset(id, name)
                .onItem().ifNull().failWith(() -> new NotFoundException("%s has no file %s".formatted(id, name)))
                .map(content -> Response.ok(content.bytes(), content.asset().contentType())
                        .header("Cache-Control", "public, max-age=300")
                        .header("X-Content-Type-Options", "nosniff")
                        .build());
    }

    @PUT
    @Path("{id}/assets/{name}")
    @Consumes(MediaType.WILDCARD)
    public Uni<Asset> saveAsset(@RestPath String id, @RestPath String name, byte[] content) {
        if (content == null || content.length == 0) throw new IllegalArgumentException("the file is empty");
        return registry.saveAsset(id, name, content).onItem().ifNull().failWith(() -> unknown(id));
    }

    @DELETE
    @Path("{id}/assets/{name}")
    public Uni<Response> removeAsset(@RestPath String id, @RestPath String name) {
        return registry.removeAsset(id, name)
                .map(removed -> removed ? Response.noContent().build() : Response.status(404).build());
    }

    /** Removes a demo business and its files (204); 404 when there is none, 409 when it is not a demo one. */
    @DELETE
    @Path("{id}")
    public Uni<Response> remove(@RestPath String id) {
        return registry.remove(id).map(removed -> removed ? Response.noContent().build() : Response.status(404).build());
    }

    private static NotFoundException unknown(String id) {
        return new NotFoundException("No business %s".formatted(id));
    }
}
