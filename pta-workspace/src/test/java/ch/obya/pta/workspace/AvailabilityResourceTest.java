package ch.obya.pta.workspace;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;

/** The coach's availability for appointments, in the business (luisa-castaneda in the tests): their own only. */
@QuarkusTest
@ConnectWireMock
class AvailabilityResourceTest {

    static final String LEA = "c0000000-0000-0000-0000-000000000001";
    static final String MARCO = "c0000000-0000-0000-0000-000000000002";
    static final String LEA_HERE = "61000000-0000-0000-0000-000000000002";
    static final String AVAILABILITY = """
            {"week":[{"day":"MONDAY","from":"07:00:00","to":"12:00:00","formats":[]},
                     {"day":"SATURDAY","from":"09:00:00","to":"13:00:00","formats":["HOME","GYM"]}],
             "daysOff":[{"from":"2026-12-24","to":"2026-12-26","note":"Christmas"}],
             "bufferMinutes":30,"noticeMinutes":720,"stepMinutes":30,"homeAreas":["10"]}""";

    WireMock wiremock;

    @BeforeEach
    void services() {
        wiremock.resetToDefaultMappings();
        wiremock.register(get(urlPathEqualTo("/platform/instructors")).withQueryParam("account", equalTo(LEA))
                .willReturn(okJson("[{\"business\":\"luisa-castaneda\",\"id\":\"%s\",\"name\":\"Léa Dubois\"}]".formatted(LEA_HERE))));
        wiremock.register(get(urlPathEqualTo("/platform/instructors")).withQueryParam("account", equalTo(MARCO)).willReturn(okJson("[]")));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void the_coach_reads_and_changes_their_availability() {
        wiremock.register(get(urlPathEqualTo("/instructors/%s/availability".formatted(LEA_HERE))).willReturn(okJson(AVAILABILITY)));
        given().when().get("/api/availability").then().statusCode(200)
                .body("week.day", contains("MONDAY", "SATURDAY"), "week[1].formats", org.hamcrest.Matchers.containsInAnyOrder("HOME", "GYM"),
                        "daysOff[0].note", org.hamcrest.Matchers.equalTo("Christmas"),
                        "noticeMinutes", org.hamcrest.Matchers.equalTo(720));

        wiremock.register(put(urlPathEqualTo("/instructors/%s/availability".formatted(LEA_HERE))).willReturn(okJson(AVAILABILITY)));
        given().header("X-PTA-Request", "1").contentType("application/json").body(AVAILABILITY)
                .when().put("/api/availability").then().statusCode(200);
        wiremock.verifyThat(putRequestedFor(urlPathEqualTo("/instructors/%s/availability".formatted(LEA_HERE)))
                .withRequestBody(equalToJson(AVAILABILITY, true, false))
                .withHeader("X-PTA-Tenant", equalTo("luisa-castaneda")));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = LEA))
    void none_defined_yet_and_an_invalid_one_refused_with_why() {
        wiremock.register(get(urlPathEqualTo("/instructors/%s/availability".formatted(LEA_HERE))).willReturn(notFound()));
        given().when().get("/api/availability").then().statusCode(200)
                .body("week", empty(), "stepMinutes", org.hamcrest.Matchers.equalTo(30));

        wiremock.register(put(urlPathEqualTo("/instructors/%s/availability".formatted(LEA_HERE)))
                .willReturn(aResponse().withStatus(422).withHeader("Content-Type", "application/problem+json")
                        .withBody("{\"status\":422,\"detail\":\"The availability needs opening hours ending after they start.\"}")));
        given().header("X-PTA-Request", "1").contentType("application/json").body(AVAILABILITY)
                .when().put("/api/availability").then().statusCode(422).body("detail", containsString("ending after they start"));
    }

    @Test
    @TestSecurity(user = "marco", roles = "coach")
    @OidcSecurity(claims = @Claim(key = "sub", value = MARCO))
    void a_coach_of_another_business_has_none_here() {
        given().when().get("/api/availability").then().statusCode(404);
        given().header("X-PTA-Request", "1").contentType("application/json").body(AVAILABILITY)
                .when().put("/api/availability").then().statusCode(404);
        wiremock.verifyThat(0, putRequestedFor(urlPathMatching("/instructors/.*/availability")));
    }
}
