package ch.obya.pta.workspace.auth;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.jwt.JsonWebToken;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.edge.CurrentBusiness;
import ch.obya.pta.workspace.agenda.Coach;

/**
 * Who is signed in, for the SPA: any signed-in user may ask, so that someone who is not a coach, or not one of this
 * business, is told so instead of getting errors.
 */
@Path("/me")
@Produces(MediaType.APPLICATION_JSON)
public class MeResource {

    /** The role every other API call requires. */
    public static final String COACH = "coach";

    /**
     * @param coach    has the coach role
     * @param business the business whose workspace this is
     * @param instructor the coach as an instructor of this business; absent when they do not work for it
     * @param businesses every business they coach for (their agenda spans them), this one first
     * @param languages  the languages the workspace speaks for the business, in the order of the switch
     */
    public record Me(String name, boolean coach, Business business, Instructor instructor,
                     java.util.List<Coach.Business> businesses, java.util.List<String> languages, String defaultLanguage) {
    }

    /** @param offerings what it offers (APPOINTMENTS, GROUP_CLASSES, PASSES); absent: not known, all */
    public record Business(String id, String name, java.util.Set<String> offerings) {
    }

    public record Instructor(java.util.UUID id, String name) {
    }

    @Inject
    SecurityIdentity identity;

    @Inject
    TenantContext tenant;

    @Inject
    CurrentBusiness current;

    @Inject
    Coach coach;

    @GET
    public Uni<Me> me() {
        var id = tenant.current().value();
        var registered = current.business().map(b -> b.tenant());
        var business = new Business(id, registered.map(t -> t.name()).orElse(id), registered.map(t -> t.offerings()).orElse(null));
        var isCoach = identity.hasRole(COACH);
        var langs = current.languages();
        if (!isCoach) return Uni.createFrom().item(new Me(displayName(), false, business, null, java.util.List.of(),
                langs.languages(), langs.defaultLanguage()));
        return coach.businesses().onItem().transformToMulti(list -> io.smallrye.mutiny.Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(coach::business).collect().asList()
                .flatMap(businesses -> coach.instructor().map(i -> new Me(displayName(), true, business,
                        i.map(found -> new Instructor(found.id(), found.name())).orElse(null), businesses,
                        langs.languages(), langs.defaultLanguage())));
    }

    /** The full name, or the user name when the token has none. */
    private String displayName() {
        if (identity.getPrincipal() instanceof JsonWebToken token) {
            var name = token.<Object>getClaim("name");
            if (name != null) return name.toString();
            var preferred = token.<Object>getClaim("preferred_username");
            if (preferred != null) return preferred.toString();
        }
        return identity.getPrincipal().getName();
    }
}
