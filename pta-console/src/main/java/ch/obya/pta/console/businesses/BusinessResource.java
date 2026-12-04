package ch.obya.pta.console.businesses;

import java.util.List;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.console.Problems;

/** The platform's businesses: their registration, their sign-in, the people working for them. */
@Path("/businesses")
@Produces(MediaType.APPLICATION_JSON)
public class BusinessResource {

    private static final java.util.regex.Pattern SLUG = java.util.regex.Pattern.compile("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$");

    @Inject
    Businesses businesses;

    @GET
    public Uni<List<Businesses.Summary>> all() {
        return businesses.all();
    }

    @GET
    @Path("/{id}")
    public Uni<Businesses.Business> one(@RestPath String id) {
        return businesses.one(slug(id));
    }

    /** Registers a new business (its slug, for good) or changes one; its sign-in follows. */
    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Businesses.Business> save(@RestPath String id, Businesses.Input input) {
        return businesses.save(slug(id), input);
    }

    /** Gives someone roles in the business (owner, staff, coach); none: they no longer work for it. */
    @PUT
    @Path("/{id}/people")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Businesses.Business> person(@RestPath String id, Businesses.PersonInput input) {
        return businesses.person(slug(id), input);
    }

    private static String slug(String id) {
        if (id == null || !SLUG.matcher(id).matches()) {
            throw Problems.problem(400, "A business's id is its slug: lower-case letters, digits and dashes.");
        }
        return id;
    }
}
