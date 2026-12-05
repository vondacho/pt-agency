package ch.obya.pta.backoffice.shop;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

/** The articles sold by the agency, as held by pta-shopping. */
@RegisterRestClient(configKey = "shopping")
@org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
@Path("/articles")
public interface ShoppingClient {

    /** pta-shopping's representation, value objects included. */
    record Article(Ref id, Content name, Content description, Validity validity, Price price,
                   Set<Tag> profile, Set<Tag> grants, Quota quota, Course course, UUID program) {
    }

    record Ref(UUID id) {
    }

    record Content(String content) {
    }

    record Validity(LocalDate from, LocalDate to) {
    }

    record Price(Double value) {
    }

    record Tag(String name) {
    }

    record Quota(Integer min, Integer max) {
    }

    record Course(List<String> objectives, String level, String prerequisites, String whatToBring, Integer cancellationHours) {
    }

    /** @param tag kinds (profile tags), any of them; none: every article */
    @GET
    Uni<List<Article>> articles(@RestQuery List<String> tag);

    @GET
    @Path("/{id}")
    Uni<Article> article(@RestPath UUID id);

    @POST
    Uni<Ref> create(Article article);

    @PUT
    @Path("/{id}")
    Uni<Void> replace(@RestPath UUID id, Article article);

    /** Without force, the article is closed (no longer on sale); with force, it is removed. */
    @DELETE
    @Path("/{id}")
    Uni<Void> remove(@RestPath UUID id, @RestQuery Boolean force);
}
