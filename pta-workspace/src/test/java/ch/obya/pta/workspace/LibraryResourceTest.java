package ch.obya.pta.workspace;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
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

/** The business's exercise library (luisa-castaneda in the tests), from pta-training. */
@QuarkusTest
@ConnectWireMock
class LibraryResourceTest {

    static final String LEA = "c0000000-0000-0000-0000-000000000001";
    static final String SALSA = "70000000-0000-0000-0000-000000000011";

    WireMock wiremock;

    @BeforeEach
    void services() {
        wiremock.resetToDefaultMappings();
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void searches_the_business_library() {
        wiremock.register(get(urlPathEqualTo("/exercises")).withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda"))
                .withQueryParam("level", WireMock.equalTo("BEGINNER")).withQueryParam("equipment", WireMock.equalTo("NONE"))
                .willReturn(okJson("[{\"id\":\"%s\",\"name\":{\"en\":\"Salsa basic step\"},\"level\":\"BEGINNER\"}]".formatted(SALSA))));
        given().queryParam("level", "BEGINNER").queryParam("equipment", "NONE").queryParam("q", "")
                .get("/api/library/exercises").then().statusCode(200).body("name.en", contains("Salsa basic step"));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void writes_an_exercise_as_its_author() {
        wiremock.register(post(urlPathEqualTo("/exercises"))
                .willReturn(okJson("{\"id\":\"%s\",\"name\":{\"en\":\"Merengue\"},\"author\":\"%s\"}".formatted(SALSA, LEA)).withStatus(201)));
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"name\":{\"en\":\"Merengue\"},\"author\":\"someone-else\"}")
                .post("/api/library/exercises").then().statusCode(201).body("author", org.hamcrest.Matchers.equalTo(LEA));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/exercises")).withRequestBody(matchingJsonPath("$.author", WireMock.equalTo(LEA))));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void relays_why_an_exercise_is_refused() {
        wiremock.register(post(urlPathEqualTo("/exercises")).willReturn(aResponse().withStatus(400)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"title\":\"Bad Request\",\"status\":400,\"detail\":\"The video is a YouTube or Vimeo link (https).\"}")));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"name\":{\"en\":\"X\"},\"videoUrl\":\"x\"}")
                .post("/api/library/exercises").then().statusCode(400).body("detail", org.hamcrest.Matchers.equalTo("The video is a YouTube or Vimeo link (https)."));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void serves_and_uploads_pictures() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        wiremock.register(get(urlPathEqualTo("/exercises/%s/pictures/a.png".formatted(SALSA)))
                .willReturn(aResponse().withHeader("Content-Type", "image/png").withBody(png)));
        given().get("/api/library/exercises/%s/pictures/a.png".formatted(SALSA)).then().statusCode(200).contentType("image/png");
        wiremock.register(post(urlPathEqualTo("/exercises/%s/pictures".formatted(SALSA)))
                .willReturn(okJson("{\"name\":\"b.png\",\"contentType\":\"image/png\",\"size\":8}").withStatus(201)));
        given().header("X-PTA-Request", "1").contentType("image/png").body(png)
                .post("/api/library/exercises/%s/pictures".formatted(SALSA)).then().statusCode(201).body("name", org.hamcrest.Matchers.equalTo("b.png"));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/exercises/%s/pictures".formatted(SALSA)))
                .withHeader("Content-Type", WireMock.containing("image/png")));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void is_for_coaches() {
        given().get("/api/library/exercises").then().statusCode(403);
    }
}
