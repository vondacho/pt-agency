package ch.obya.pta.backoffice;

import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.edge.EdgeTenantResolver;
import ch.obya.pta.common.tenant.edge.TenantRegistry;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** One back office for every business: the host it is reached at names the business, as pta-tenant registers it. */
@QuarkusTest
@ConnectWireMock
@TestProfile(BusinessByHostTest.ByHost.class)
class BusinessByHostTest {

    public static class ByHost implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("pta.tenant", "");
        }
    }

    static final String LUISA = "luisa-castaneda.localhost";

    WireMock wiremock;

    @InjectMock
    @RestClient
    TenantRegistry registry;

    @Inject
    EdgeTenantResolver resolver;

    @BeforeEach
    void registry() {
        resolver.forget();
        var luisa = new TenantRegistry.Tenant("luisa-castaneda", "Luisa Castañeda", "ACTIVE", "CHF",
                Set.of("GROUP_CLASSES"), new TenantRegistry.Brand(null, null, "fr", List.of("fr"), null, null, null, null));
        when(registry.byHost(anyString(), eq("BACKOFFICE"))).thenReturn(Uni.createFrom().failure(new NotFoundException()));
        when(registry.byHost(LUISA, "BACKOFFICE")).thenReturn(Uni.createFrom().item(luisa));
        when(registry.assets("luisa-castaneda")).thenReturn(Uni.createFrom().item(List.of()));
        var closed = new TenantRegistry.Tenant("closed-studio", "Closed Studio", "SUSPENDED", "CHF", Set.of(), null);
        when(registry.byHost("closed-studio.localhost", "BACKOFFICE")).thenReturn(Uni.createFrom().item(closed));
        when(registry.assets("closed-studio")).thenReturn(Uni.createFrom().item(List.of()));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void a_suspended_business_is_closed() {
        given().header("Host", "closed-studio.localhost").when().get("/api/me").then().statusCode(503)
                .body("code", org.hamcrest.Matchers.equalTo("BusinessSuspended"),
                        "detail", org.hamcrest.Matchers.equalTo("Closed Studio is closed for the moment."));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void the_back_office_is_the_business_of_the_host() {
        given().header("Host", LUISA + ":8085").when().get("/api/me").then().statusCode(200)
                .body("business.id", org.hamcrest.Matchers.equalTo("luisa-castaneda"),
                        "business.name", org.hamcrest.Matchers.equalTo("Luisa Castañeda"),
                        "business.currency", org.hamcrest.Matchers.equalTo("CHF"),
                        // the business's own languages (its brand): French only
                        "languages", org.hamcrest.Matchers.contains("fr"), "defaultLanguage", org.hamcrest.Matchers.equalTo("fr"));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void the_services_are_asked_for_the_business_of_the_host() {
        wiremock.register(get(urlPathEqualTo("/articles")).willReturn(okJson("[]")));
        given().header("Host", LUISA).when().get("/api/articles").then().statusCode(200);
        wiremock.verifyThat(getRequestedFor(urlPathEqualTo("/articles")).withHeader("X-PTA-Tenant", equalTo("luisa-castaneda")));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void a_host_no_business_answers_at_has_no_back_office() {
        given().header("Host", "nobody.example").when().get("/api/me").then().statusCode(404);
    }
}
