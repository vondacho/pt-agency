package ch.obya.pta.console.auth;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.jwt.JsonWebToken;

import io.quarkus.security.identity.SecurityIdentity;

/**
 * Who is signed in, for the SPA: any signed-in user may ask, so that someone who is not an operator of the platform is
 * told they have no access instead of getting errors.
 */
@Path("/me")
@Produces(MediaType.APPLICATION_JSON)
public class MeResource {

    /** The platform's operator: the realm role every other API call requires. */
    public static final String OPERATOR = "operator";

    /** @param languages the languages the console speaks, in the order of the switch */
    public record Me(String name, boolean operator, java.util.List<String> languages, String defaultLanguage) {
    }

    @Inject
    SecurityIdentity identity;

    @org.eclipse.microprofile.config.inject.ConfigProperty(name = "pta.portal.languages", defaultValue = "fr,en,de,es,pt")
    java.util.List<String> languages;

    @org.eclipse.microprofile.config.inject.ConfigProperty(name = "pta.portal.default-language", defaultValue = "en")
    String defaultLanguage;

    @GET
    public Me me() {
        return new Me(displayName(), identity.hasRole(OPERATOR), languages,
                languages.contains(defaultLanguage) ? defaultLanguage : languages.getFirst());
    }

    private String displayName() {
        if (identity.getPrincipal() instanceof JsonWebToken token) {
            var name = token.<Object>getClaim("name");
            if (name != null) return name.toString();
        }
        return identity.getPrincipal().getName();
    }
}
