package ch.obya.pta.console.keycloak;

import java.net.URI;
import java.util.List;
import java.util.Map;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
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
import org.jboss.resteasy.reactive.RestResponse;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import io.smallrye.mutiny.Uni;

/**
 * Keycloak's admin API, as far as the console needs it: the businesses' organizations (alias = the business's slug),
 * their groups (the roles a business gives: owner, staff, coach) and members. The console acts as its own client,
 * {@code pta-console}, whose service account has the realm-management roles view-users, manage-users and manage-realm.
 */
@ApplicationScoped
public class KeycloakAdmin {

    public record Token(@JsonProperty("access_token") String accessToken) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Domain(String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    /** @param attributes what the sign-in pages draw the business with: ptaSite (its customer site), ptaLanguages */
    public record Organization(String id, String name, String alias, Boolean enabled, String description,
                               List<Domain> domains, Map<String, List<String>> attributes) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Group(String id, String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record User(String id, String username, String email, String firstName, String lastName, Boolean enabled,
                       Boolean emailVerified, List<String> requiredActions) {
    }

    public interface Api {
        @POST
        @Path("/realms/{realm}/protocol/openid-connect/token")
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        Uni<Token> token(@RestPath String realm, @FormParam("grant_type") String grantType,
                         @FormParam("client_id") String clientId, @FormParam("client_secret") String clientSecret);

        @GET
        @Path("/admin/realms/{realm}/organizations")
        Uni<List<Organization>> organizations(@HeaderParam("Authorization") String auth, @RestPath String realm,
                                              @RestQuery Integer first, @RestQuery Integer max,
                                              @RestQuery Boolean briefRepresentation);

        @POST
        @Path("/admin/realms/{realm}/organizations")
        @Consumes(MediaType.APPLICATION_JSON)
        Uni<RestResponse<Void>> createOrganization(@HeaderParam("Authorization") String auth, @RestPath String realm,
                                                   Organization organization);

        @PUT
        @Path("/admin/realms/{realm}/organizations/{id}")
        @Consumes(MediaType.APPLICATION_JSON)
        Uni<Void> updateOrganization(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                                     Organization organization);

        @GET
        @Path("/admin/realms/{realm}/organizations/{id}/groups")
        Uni<List<Group>> groups(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id);

        @POST
        @Path("/admin/realms/{realm}/organizations/{id}/groups")
        @Consumes(MediaType.APPLICATION_JSON)
        Uni<Void> createGroup(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                              Group group);

        @GET
        @Path("/admin/realms/{realm}/organizations/{id}/groups/{group}/members")
        Uni<List<User>> groupMembers(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                                     @RestPath String group, @RestQuery Integer max);

        @PUT
        @Path("/admin/realms/{realm}/organizations/{id}/groups/{group}/members/{user}")
        Uni<Void> joinGroup(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                            @RestPath String group, @RestPath String user);

        @DELETE
        @Path("/admin/realms/{realm}/organizations/{id}/groups/{group}/members/{user}")
        Uni<Void> leaveGroup(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                             @RestPath String group, @RestPath String user);

        @GET
        @Path("/admin/realms/{realm}/organizations/{id}/members")
        Uni<List<User>> members(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                                @RestQuery Integer max);

        @POST
        @Path("/admin/realms/{realm}/organizations/{id}/members")
        @Consumes(MediaType.APPLICATION_JSON)
        Uni<Void> addMember(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                            String userId);

        @DELETE
        @Path("/admin/realms/{realm}/organizations/{id}/members/{user}")
        Uni<Void> removeMember(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                               @RestPath String user);

        @GET
        @Path("/admin/realms/{realm}/users")
        Uni<List<User>> usersByEmail(@HeaderParam("Authorization") String auth, @RestPath String realm,
                                     @RestQuery String email, @RestQuery boolean exact);

        @POST
        @Path("/admin/realms/{realm}/users")
        @Consumes(MediaType.APPLICATION_JSON)
        Uni<RestResponse<Void>> createUser(@HeaderParam("Authorization") String auth, @RestPath String realm, User user);

        @PUT
        @Path("/admin/realms/{realm}/users/{id}/execute-actions-email")
        @Consumes(MediaType.APPLICATION_JSON)
        Uni<Void> actionsEmail(@HeaderParam("Authorization") String auth, @RestPath String realm, @RestPath String id,
                               List<String> actions);
    }

    @ConfigProperty(name = "pta.keycloak.realm-url")
    String realmUrl;

    @ConfigProperty(name = "quarkus.oidc.client-id")
    String clientId;

    @ConfigProperty(name = "quarkus.oidc.credentials.secret")
    String clientSecret;

    Api api;
    String realm;

    @PostConstruct
    void init() {
        var url = realmUrl.endsWith("/") ? realmUrl.substring(0, realmUrl.length() - 1) : realmUrl;
        int at = url.lastIndexOf("/realms/");
        if (at < 0) throw new IllegalStateException("Not a realm URL: " + realmUrl);
        realm = url.substring(at + "/realms/".length());
        api = QuarkusRestClientBuilder.newBuilder().baseUri(URI.create(url.substring(0, at))).build(Api.class);
    }

    /** A call of the admin API, with a fresh token of the service account. */
    public <T> Uni<T> call(java.util.function.BiFunction<Api, String, Uni<T>> work) {
        return api.token(realm, "client_credentials", clientId, clientSecret)
                .flatMap(t -> work.apply(api, "Bearer " + t.accessToken()));
    }

    public String realm() {
        return realm;
    }

    /** The id at the end of a created resource's Location. */
    public static String createdId(RestResponse<?> response) {
        var location = response.getLocation();
        if (location == null) throw new IllegalStateException("Keycloak gave no location (" + response.getStatus() + ")");
        var path = location.getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }

}
