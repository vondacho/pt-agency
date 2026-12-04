package ch.obya.pta.www.me;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import io.smallrye.mutiny.Uni;

/**
 * The accounts at the identity provider (Keycloak's admin API), as far as pta-www needs them: linking an account to
 * its participant in the request's business (a {@value #CUSTOMERS} value {@code business/customer id}, which only an
 * administrator may set; an account is a participant of each business on its own). pta-www acts as the client
 * {@code pta-registration}, whose service account may view and manage users.
 */
@ApplicationScoped
public class KeycloakAccounts {

    static final String CUSTOMER_ID = "customer_id";
    static final String CUSTOMERS = "customers";

    @jakarta.inject.Inject
    ch.obya.pta.common.tenant.TenantContext tenant;

    /** The business whose customers were linked by {@value #CUSTOMER_ID} before the platform. */
    @ConfigProperty(name = "pta.tenant.legacy")
    java.util.Optional<String> legacy;

    public record Token(@JsonProperty("access_token") String accessToken) {
    }

    public record Account(String id, String username) {
    }

    /** The realm's token endpoint and admin API, relative to Keycloak's base URL. */
    public interface Api {
        @POST
        @Path("/realms/{realm}/protocol/openid-connect/token")
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        Uni<Token> token(@RestPath String realm, @FormParam("grant_type") String grantType,
                         @FormParam("client_id") String clientId, @FormParam("client_secret") String clientSecret);

        /** @param q {@code attribute:value} */
        @GET
        @Path("/admin/realms/{realm}/users")
        Uni<List<Account>> search(@HeaderParam("Authorization") String authorization, @RestPath String realm,
                                  @RestQuery String q, @RestQuery boolean exact);

        @GET
        @Path("/admin/realms/{realm}/users/{id}")
        Uni<ObjectNode> user(@HeaderParam("Authorization") String authorization, @RestPath String realm, @RestPath String id);

        @PUT
        @Path("/admin/realms/{realm}/users/{id}")
        @Consumes(MediaType.APPLICATION_JSON)
        Uni<Void> update(@HeaderParam("Authorization") String authorization, @RestPath String realm, @RestPath String id,
                         ObjectNode user);
    }

    /** The realm's URL, e.g. {@code http://localhost:8180/realms/pta}: the one the apps sign in with. */
    @ConfigProperty(name = "pta.registration.realm-url")
    String realmUrl;

    @ConfigProperty(name = "pta.registration.client-id", defaultValue = "pta-registration")
    String clientId;

    @ConfigProperty(name = "pta.registration.client-secret")
    String clientSecret;

    private Api api;
    private String realm;

    @PostConstruct
    void init() {
        var url = realmUrl.endsWith("/") ? realmUrl.substring(0, realmUrl.length() - 1) : realmUrl;
        int at = url.lastIndexOf("/realms/");
        if (at < 0) throw new IllegalStateException("Not a realm URL: " + realmUrl);
        realm = url.substring(at + "/realms/".length());
        api = QuarkusRestClientBuilder.newBuilder().baseUri(URI.create(url.substring(0, at))).build(Api.class);
    }

    private Uni<String> authorization() {
        return api.token(realm, "client_credentials", clientId, clientSecret).map(t -> "Bearer " + t.accessToken());
    }

    /** The accounts already linked to that participant of the request's business. */
    public Uni<List<Account>> linkedTo(UUID customer) {
        var business = tenant.current().value();
        return authorization().flatMap(auth -> api.search(auth, realm, CUSTOMERS + ":" + business + "/" + customer, true)
                .flatMap(linked -> !linked.isEmpty() || legacy.map(String::strip).filter(business::equals).isEmpty()
                        ? Uni.createFrom().item(linked)
                        : api.search(auth, realm, CUSTOMER_ID + ":" + customer, true)));
    }

    /**
     * Links the account to the participant of the request's business: a {@value #CUSTOMERS} value, replacing the one
     * of that business; the other businesses' and the other attributes kept.
     */
    public Uni<Void> link(String account, UUID customer) {
        var prefix = tenant.current().value() + "/";
        return authorization().flatMap(auth -> api.user(auth, realm, account).flatMap(user -> {
            var attributes = user.has("attributes") && user.get("attributes").isObject()
                    ? (ObjectNode) user.get("attributes") : user.putObject("attributes");
            var kept = new java.util.ArrayList<String>();
            if (attributes.get(CUSTOMERS) instanceof ArrayNode existing) {
                existing.forEach(v -> {
                    if (!v.asText().startsWith(prefix)) kept.add(v.asText());
                });
            }
            ArrayNode values = attributes.putArray(CUSTOMERS);
            kept.forEach(values::add);
            values.add(prefix + customer);
            return api.update(auth, realm, account, user);
        }));
    }
}
