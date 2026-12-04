package ch.obya.pta.backoffice.auth;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.jwt.JsonWebToken;

import io.quarkus.security.identity.SecurityIdentity;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.edge.CurrentBusiness;

/**
 * Who is signed in, for the SPA: any signed-in user may ask, so that someone who is not staff is told they have no
 * access instead of getting errors.
 */
@Path("/me")
@Produces(MediaType.APPLICATION_JSON)
public class MeResource {

    /** The role every other API call requires. */
    public static final String STAFF = "staff";
    /** The business's owner: its money and settings (e.g. where its customers' payments go). */
    public static final String OWNER = "owner";

    /**
     * @param business  the business whose back office this is
     * @param languages the languages it speaks for the business, in the order of the switch
     */
    public record Me(String name, boolean staff, boolean owner, Business business, java.util.List<String> languages,
                     String defaultLanguage) {
    }

    /**
     * @param id       its slug on the platform
     * @param currency its prices' currency (ISO), when pta-tenant knows the business
     */
    public record Business(String id, String name, String currency) {
    }

    @Inject
    SecurityIdentity identity;

    @Inject
    TenantContext tenant;

    @Inject
    CurrentBusiness current;

    @GET
    public Me me() {
        var id = tenant.current().value();
        var name = current.business().map(b -> b.tenant().name()).orElse(id);
        var currency = current.business().map(b -> b.tenant().currency()).orElse(null);
        var langs = current.languages();
        return new Me(displayName(), identity.hasRole(STAFF), identity.hasRole(OWNER), new Business(id, name, currency),
                langs.languages(), langs.defaultLanguage());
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
