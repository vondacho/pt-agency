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

/** The business's programmes (luisa-castaneda in the tests), from pta-training. */
@QuarkusTest
@ConnectWireMock
class ProgramsResourceTest {

    static final String LEA = "c0000000-0000-0000-0000-000000000001";
    static final String CAMILLE = "21000000-0000-0000-0000-000000000001";
    static final String DANCE_FIT = "72000000-0000-0000-0000-000000000011";

    WireMock wiremock;

    @BeforeEach
    void services() {
        wiremock.resetToDefaultMappings();
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void lists_programmes_with_their_client_name() {
        wiremock.register(get(urlPathEqualTo("/programs")).withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda"))
                .willReturn(okJson("[{\"id\":\"p1\",\"customer\":\"%s\",\"title\":\"Dance without pain\"},{\"id\":\"%s\",\"title\":\"Dance fit, 4 weeks\"}]".formatted(CAMILLE, DANCE_FIT))));
        wiremock.register(get(urlPathEqualTo("/customers/" + CAMILLE))
                .willReturn(okJson("{\"firstName\":{\"content\":\"Camille\"},\"lastName\":{\"content\":\"Roux\"}}")));
        given().get("/api/programs").then().statusCode(200)
                .body("title", contains("Dance without pain", "Dance fit, 4 weeks"))
                .body("customerName", contains("Camille Roux", null));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void creates_and_copies_as_the_coach() {
        wiremock.register(post(urlPathEqualTo("/programs")).willReturn(okJson("{\"id\":\"p2\"}").withStatus(201)));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"title\":\"X\",\"author\":\"other\"}")
                .post("/api/programs").then().statusCode(201);
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/programs")).withRequestBody(matchingJsonPath("$.author", WireMock.equalTo(LEA))));

        wiremock.register(post(urlPathEqualTo("/programs/%s/copy".formatted(DANCE_FIT))).willReturn(okJson("{\"id\":\"p3\"}").withStatus(201)));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"customer\":\"%s\",\"author\":\"other\"}".formatted(CAMILLE))
                .post("/api/programs/%s/copy".formatted(DANCE_FIT)).then().statusCode(201);
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/programs/%s/copy".formatted(DANCE_FIT)))
                .withRequestBody(matchingJsonPath("$.author", WireMock.equalTo(LEA)))
                .withRequestBody(matchingJsonPath("$.customer", WireMock.equalTo(CAMILLE))));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void is_for_coaches() {
        given().get("/api/programs").then().statusCode(403);
    }
}
