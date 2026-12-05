package ch.obya.pta.workspace;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;

/** Clients' training profiles for the coaches of their business (luisa-castaneda in the tests). */
@QuarkusTest
@ConnectWireMock
class ProfilesResourceTest {

    static final String LEA = "c0000000-0000-0000-0000-000000000001";
    static final String CAMILLE = "21000000-0000-0000-0000-000000000001";
    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    static final String ANAMNESIS = """
            {"customer":"%s","version":1,"level":"BEGINNER","conditions":["KNEE"],"screening":{"BONE_OR_JOINT":true},
             "submittedAt":"2026-12-01T18:00:00Z","doctorFirst":true,"reviewed":false}""".formatted(CAMILLE);

    WireMock wiremock;

    @BeforeEach
    void services() {
        wiremock.resetToDefaultMappings();
        wiremock.register(get(urlPathEqualTo("/customers/" + CAMILLE)).withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda"))
                .willReturn(okJson("{\"firstName\":{\"content\":\"Camille\"},\"lastName\":{\"content\":\"Roux\"},\"email\":{\"address\":\"camille@example.com\"}}")));
        wiremock.register(get(urlPathEqualTo("/platform/instructors")).withQueryParam("account", WireMock.equalTo(LEA))
                .willReturn(okJson("[{\"business\":\"luisa-castaneda\",\"id\":\"61000000-0000-0000-0000-000000000002\",\"name\":\"Léa\"}]")));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void lists_the_profiles_to_review_with_their_names() {
        wiremock.register(get(urlPathEqualTo("/anamneses/to-review")).withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda"))
                .willReturn(okJson("[" + ANAMNESIS + "]")));
        given().get("/api/profiles/to-review").then().statusCode(200)
                .body("name", contains("Camille Roux")).body("doctorFirst", contains(true));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void shows_a_client_profile_with_its_history_and_the_library_for_them() {
        wiremock.register(get(urlPathEqualTo("/customers/%s/anamnesis".formatted(CAMILLE))).willReturn(okJson(ANAMNESIS)));
        wiremock.register(get(urlPathEqualTo("/customers/%s/anamnesis/history".formatted(CAMILLE)))
                .willReturn(okJson("[" + ANAMNESIS + "]")));
        wiremock.register(get(urlPathEqualTo("/customers/%s/exercises".formatted(CAMILLE)))
                .willReturn(okJson("[{\"exercise\":{\"name\":{\"en\":\"Reggaeton squat jump\"}},\"suitable\":false,\"flags\":[\"KNEE\"]}]")));
        given().get("/api/profiles/" + CAMILLE).then().statusCode(200)
                .body("name", org.hamcrest.Matchers.equalTo("Camille Roux"))
                .body("anamnesis.conditions", contains("KNEE"))
                .body("history", hasSize(1)).body("history[0].screening", org.hamcrest.Matchers.nullValue())
                .body("fittings[0].flags", contains("KNEE"));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void a_client_without_a_profile_yet() {
        wiremock.register(get(urlPathEqualTo("/customers/%s/anamnesis".formatted(CAMILLE))).willReturn(notFound()));
        wiremock.register(get(urlPathEqualTo("/customers/%s/anamnesis/history".formatted(CAMILLE))).willReturn(okJson("[]")));
        wiremock.register(get(urlPathEqualTo("/customers/%s/exercises".formatted(CAMILLE))).willReturn(notFound()));
        given().get("/api/profiles/" + CAMILLE).then().statusCode(200)
                .body("anamnesis", org.hamcrest.Matchers.nullValue()).body("fittings", hasSize(0));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void the_coach_reviews_as_themself() {
        wiremock.register(post(urlPathEqualTo("/customers/%s/anamnesis/review".formatted(CAMILLE)))
                .willReturn(okJson("{\"version\":2,\"reviewed\":true}")));
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"level\":\"BEGINNER\",\"conditions\":[\"KNEE\"],\"reviewNotes\":\"No jumps.\",\"coach\":\"someone-else\",\"consent\":true}")
                .post("/api/profiles/%s/review".formatted(CAMILLE)).then().statusCode(200);
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/customers/%s/anamnesis/review".formatted(CAMILLE)))
                .withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda"))
                .withRequestBody(matchingJsonPath("$.coach", WireMock.equalTo(LEA)))
                .withRequestBody(matchingJsonPath("$.reviewNotes", WireMock.equalTo("No jumps.")))
                .withRequestBody(WireMock.notContaining("consent")));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void never_in_a_business_the_coach_does_not_coach_for() {
        given().queryParam("business", "francois-marques").get("/api/profiles/" + ALICE).then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void is_for_coaches() {
        given().get("/api/profiles/to-review").then().statusCode(403);
    }
}
