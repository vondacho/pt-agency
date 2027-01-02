package ch.obya.pta.customer.infrastructure.web;

import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.TeamMail;
import ch.obya.pta.customer.application.TeamService;

/** The e-mails to who works for the business, and about anybody's second factor. Internal API: that the owner asks is the back office's to check. */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class TeamResource {

    /** @param roles what they do for the business from now on */
    public record Welcome(String address, Set<TeamMail.Role> roles) {
    }

    /** @param language what they read, when it is known: a client's */
    public record FactorRemoval(String address, String language) {
    }

    @Inject
    TeamService service;

    /** Tells someone who has an account on the platform already that they now work for the business too. */
    @POST
    @Path("team-welcomes")
    @Consumes("application/json")
    public Uni<Void> welcome(Welcome input) {
        if (input == null || input.address() == null || input.roles() == null || input.roles().isEmpty()) {
            throw new BadRequestException("address and roles are required");
        }
        return service.welcome(input.address(), input.roles());
    }

    /** Tells someone, of the team or a client, that the second factor of their account was removed. */
    @POST
    @Path("second-factor-removals")
    @Consumes("application/json")
    public Uni<Void> factorRemoved(FactorRemoval input) {
        if (input == null || input.address() == null) throw new BadRequestException("address is required");
        return service.factorRemoved(input.address(), input.language());
    }
}
