package ch.obya.pta.workspace;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;

/** The marketplace of pta-training, for Luisa Castañeda's coaches (luisa-castaneda in the tests). */
@QuarkusTest
@ConnectWireMock
class MarketplaceResourceTest {

    static final String LEA = "c0000000-0000-0000-0000-000000000001";
    static final String PUSH_UP = "70000000-0000-0000-0000-000000000003";

    WireMock wiremock;

    @BeforeEach
    void services() {
        wiremock.resetToDefaultMappings();
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques"))
                .willReturn(okJson("{\"id\":\"francois-marques\",\"name\":\"François Marques\"}")));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void offers_with_the_sharing_business_name() {
        wiremock.register(get(urlPathEqualTo("/marketplace")).withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda"))
                .willReturn(okJson("[{\"id\":\"%s\",\"name\":{\"en\":\"Push-up\"},\"owner\":\"francois-marques\",\"used\":false}]".formatted(PUSH_UP))));
        given().get("/api/marketplace").then().statusCode(200)
                .body("name.en", contains("Push-up")).body("ownerName", contains("François Marques"));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void copies_as_the_coach_and_the_library_names_whose_it_is() {
        wiremock.register(post(urlPathEqualTo("/marketplace/%s/copy".formatted(PUSH_UP)))
                .willReturn(okJson("{\"id\":\"c1\",\"copiedFrom\":\"francois-marques\"}").withStatus(201)));
        given().header("X-PTA-Request", "1").post("/api/marketplace/%s/copy".formatted(PUSH_UP)).then().statusCode(201)
                .body("copiedFromName", org.hamcrest.Matchers.equalTo("François Marques"));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/marketplace/%s/copy".formatted(PUSH_UP)))
                .withRequestBody(matchingJsonPath("$.author", WireMock.equalTo(LEA))));

        wiremock.register(get(urlPathEqualTo("/exercises")).willReturn(okJson(
                "[{\"id\":\"%s\",\"name\":{\"en\":\"Push-up\"},\"owner\":\"francois-marques\"},{\"id\":\"e2\",\"name\":{\"en\":\"Salsa\"}}]".formatted(PUSH_UP))));
        given().get("/api/library/exercises").then().statusCode(200).body("ownerName", contains("François Marques", null));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void is_for_coaches() {
        given().get("/api/marketplace").then().statusCode(403);
    }
}
