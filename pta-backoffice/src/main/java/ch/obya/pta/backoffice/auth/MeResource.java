package ch.obya.pta.backoffice.auth;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.jwt.JsonWebToken;

import io.quarkus.security.identity.SecurityIdentity;

/**
 * Who is signed in, for the SPA: any signed-in user may ask, so that someone who is not staff is told they have no
 * access instead of getting errors.
 */
@Path("/me")
@Produces(MediaType.APPLICATION_JSON)
public class MeResource {

    /** The role every other API call requires. */
    public static final String STAFF = "staff";

    public record Me(String name, boolean staff) {
    }

    @Inject
    SecurityIdentity identity;

    @GET
    public Me me() {
        return new Me(displayName(), identity.hasRole(STAFF));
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
