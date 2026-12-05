package ch.obya.pta.www.brand;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.edge.TenantRegistry;
import ch.obya.pta.common.tenant.edge.EdgeTenantResolver;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** One site for every business: the host it is reached at names the business, its brand comes from pta-tenant. */
@QuarkusTest
@TestProfile(BrandByHostTest.ByHost.class)
class BrandByHostTest {

    public static class ByHost implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("pta.tenant", "");
        }
    }

    static final String LUISA = "luisa-castaneda.localhost";

    @InjectMock
    @RestClient
    TenantRegistry registry;

    @Inject
    EdgeTenantResolver resolver;

    @BeforeEach
    void registry() {
        resolver.forget();
        var links = new LinkedHashMap<String, String>();
        links.put("Instagram", "https://instagram.example/luisa");
        links.put("Facebook", "https://facebook.example/luisa");
        var luisa = new TenantRegistry.Tenant("luisa-castaneda", "Luisa Castañeda", "ACTIVE", "CHF",
                Set.of("GROUP_CLASSES", "PASSES"),
                new TenantRegistry.Brand(Map.of("fr", "Bougez avec Luisa"), Map.of(), "fr", List.of("fr", "en"),
                        new TenantRegistry.Contact("Salle de danse", null, "luisa@example.test", null), links, 8,
                        List.of("50% 30%")));
        when(registry.byHost(anyString(), eq("WWW"))).thenReturn(Uni.createFrom().failure(new NotFoundException()));
        when(registry.byHost(LUISA, "WWW")).thenReturn(Uni.createFrom().item(luisa));
        when(registry.assets("luisa-castaneda")).thenReturn(Uni.createFrom().item(List.of(
                new TenantRegistry.Asset("logo.png", "image/png", 3, null, null),
                new TenantRegistry.Asset("banner.jpg", "image/jpeg", 10, 1600, 900))));
        when(registry.asset("luisa-castaneda", "logo.png"))
                .thenReturn(Uni.createFrom().item(RestResponse.ok(new byte[]{1, 2, 3})));
    }

    @Test
    void the_brand_is_the_business_of_the_host() {
        given().header("Host", LUISA + ":8081").when().get("/api/brand").then().statusCode(200)
                .body("name", equalTo("Luisa Castañeda"),
                        "currency", equalTo("CHF"),
                        "defaultLanguage", equalTo("fr"),
                        "languages", contains("fr", "en"),
                        "tagline.fr", equalTo("Bougez avec Luisa"),
                        "contact.place", equalTo("Salle de danse"),
                        // in the business's order
                        "links.label", contains("Instagram", "Facebook"),
                        "logo", equalTo("/brand/logo.png"),
                        "banners.url", contains("/brand/banner.jpg"),
                        "banners[0].width", equalTo(1600),
                        "banners[0].position", equalTo("50% 30%"),
                        "bannerSeconds", equalTo(8),
                        "offerings", containsInAnyOrder("GROUP_CLASSES", "PASSES"),
                        // none of its own: the site's words
                        "messages", nullValue());
    }

    @Test
    void the_logo_whatever_its_kind_for_the_sign_in_pages() {
        given().header("Host", LUISA).when().get("/brand/logo").then().statusCode(200).contentType("image/png");
        when(registry.asset("luisa-castaneda", "banner.jpg")).thenReturn(Uni.createFrom().item(RestResponse.ok(new byte[]{4, 5})));
        given().header("Host", LUISA).when().get("/brand/banner").then().statusCode(200).contentType("image/jpeg");
        given().header("Host", "nobody.example").when().get("/brand/logo").then().statusCode(404);
    }

    @Test
    void a_host_no_business_answers_at_has_no_site() {
        given().header("Host", "nobody.example").when().get("/api/brand").then().statusCode(404)
                .contentType("application/problem+json");
        given().header("Host", "nobody.example").when().get("/brand/logo.svg").then().statusCode(404);
    }

    @Test
    void the_business_files_come_from_pta_tenant_and_the_defaults_for_the_others() {
        given().header("Host", LUISA).when().get("/brand/logo.png").then().statusCode(200)
                .contentType("image/png").header("Cache-Control", "public, max-age=300");
        // not the business's: the built-in one
        given().header("Host", LUISA).when().get("/brand/theme.css").then().statusCode(200).contentType(org.hamcrest.Matchers.containsString("text/css"));
    }

    @Test
    void the_registry_is_asked_once_per_host() {
        given().header("Host", LUISA).when().get("/api/brand").then().statusCode(200);
        given().header("Host", LUISA.toUpperCase()).when().get("/api/brand").then().statusCode(200);
        given().header("Host", LUISA).when().get("/brand/logo.png").then().statusCode(200);
        verify(registry, times(1)).byHost(LUISA, "WWW");
    }
}
