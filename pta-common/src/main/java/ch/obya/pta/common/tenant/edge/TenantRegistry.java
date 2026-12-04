package ch.obya.pta.common.tenant.edge;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;
import org.jboss.resteasy.reactive.RestResponse;

import io.smallrye.mutiny.Uni;

/**
 * The platform's registry of businesses (pta-tenant): which one a portal serves at a host, its brand and brand files.
 * Base URL: {@code quarkus.rest-client.tenant.url}.
 */
@RegisterRestClient(configKey = "tenant")
@Path("/tenants")
public interface TenantRegistry {

    record Tenant(String id, String name, String status, String currency, Set<String> offerings, Brand brand) {
    }

    record Brand(Map<String, String> tagline, Map<String, String> subline, String defaultLanguage,
                 List<String> languages, Contact contact, LinkedHashMap<String, String> links, Integer bannerSeconds,
                 List<String> bannerPositions) {
    }

    record Contact(String place, String address, String email, String phone) {
    }

    /** A brand file; a picture's size when known. */
    record Asset(String name, String contentType, long size, Integer width, Integer height) {
    }

    /** 404 when there is no such business. */
    @GET
    @Path("{id}")
    Uni<Tenant> tenant(@RestPath String id);

    /** 404 when no business's portal answers at the host. */
    @GET
    @Path("by-host/{host}")
    Uni<Tenant> byHost(@RestPath String host, @RestQuery String portal);

    @GET
    @Path("{id}/assets")
    Uni<List<Asset>> assets(@RestPath String id);

    @GET
    @Path("{id}/assets/{name}")
    Uni<RestResponse<byte[]>> asset(@RestPath String id, @RestPath String name);
}
