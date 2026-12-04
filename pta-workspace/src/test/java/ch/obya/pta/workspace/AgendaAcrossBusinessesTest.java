package ch.obya.pta.workspace;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.ClaimType;
import io.quarkus.test.security.oidc.OidcSecurity;

import ch.obya.pta.common.tenant.edge.BusinessRoles;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;

/**
 * One coach, several businesses: Léa coaches at Luisa's (the workspace's business in the tests) and at François's. Her
 * agenda holds both businesses' sessions, each asked of its own business, in their order.
 */
@QuarkusTest
@ConnectWireMock
class AgendaAcrossBusinessesTest {

    static final String LEA = "c0000000-0000-0000-0000-000000000001";
    static final String AT_LUISA = "61000000-0000-0000-0000-000000000002";
    static final String AT_FRANCOIS = "60000000-0000-0000-0000-000000000001";
    static final String ZUMBA = "01000000-0000-0000-0000-000000000003";
    static final String HIIT = "00000000-0000-0000-0000-000000000011";
    static final String NORA = "20000000-0000-0000-0000-000000000001";
    static final String DAY = LocalDate.now().minusDays(1).toString();
    static final String BOTH = "{\"luisa-castaneda\": {\"groups\": [\"/coach\"]}, \"francois-marques\": {\"groups\": [\"/coach\"]}}";

    WireMock wiremock;

    private static com.github.tomakehurst.wiremock.client.MappingBuilder of(String business,
                                                                           com.github.tomakehurst.wiremock.client.MappingBuilder call) {
        return call.withHeader("X-PTA-Tenant", equalTo(business));
    }

    private static String session(String id, String title, String start, String stop) {
        return """
                {"id":"%s","title":"%s","day":"%s","start":"%s","stop":"%s","bookedSeats":1,"waitlisted":0,"confirmed":true}"""
                .formatted(id, title, DAY, start, stop);
    }

    @BeforeEach
    void services() {
        wiremock.resetToDefaultMappings();
        wiremock.register(of("luisa-castaneda", get(urlPathEqualTo("/instructors")).withQueryParam("account", equalTo(LEA)))
                .willReturn(okJson("[{\"id\":\"%s\",\"name\":\"Léa Dubois\"}]".formatted(AT_LUISA))));
        wiremock.register(of("francois-marques", get(urlPathEqualTo("/instructors")).withQueryParam("account", equalTo(LEA)))
                .willReturn(okJson("[{\"id\":\"%s\",\"name\":\"Léa Dubois\"}]".formatted(AT_FRANCOIS))));
        wiremock.register(of("luisa-castaneda", get(urlPathEqualTo("/sessions")).withQueryParam("instructor", equalTo(AT_LUISA)))
                .willReturn(okJson("[" + session(ZUMBA, "Zumba Gold", "10:00:00", "11:00:00") + "]")));
        wiremock.register(of("francois-marques", get(urlPathEqualTo("/sessions")).withQueryParam("instructor", equalTo(AT_FRANCOIS)))
                .willReturn(okJson("[" + session(HIIT, "Small group HIIT", "07:00:00", "08:00:00") + "]")));
        wiremock.register(of("luisa-castaneda", get(urlPathEqualTo("/sessions/%s/bookings".formatted(ZUMBA)))).willReturn(okJson("[]")));
        wiremock.register(of("francois-marques", get(urlPathEqualTo("/sessions/%s/bookings".formatted(HIIT))))
                .willReturn(okJson("[{\"participant\":{\"id\":\"%s\"},\"status\":\"DONE\"}]".formatted(NORA))));
        wiremock.register(of("francois-marques", get(urlPathEqualTo("/customers/" + NORA)))
                .willReturn(okJson("{\"firstName\":{\"content\":\"Nora\"},\"lastName\":{\"content\":\"Fischer\"}}")));
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques"))
                .willReturn(okJson("{\"id\":\"francois-marques\",\"name\":\"François Marques\"}")));
    }

    @Test
    @TestSecurity(user = "lea", augmentors = BusinessRoles.class)
    @OidcSecurity(claims = {@Claim(key = "sub", value = LEA), @Claim(key = "organization", type = ClaimType.JSON_OBJECT, value = BOTH)})
    void the_agenda_spans_every_business_the_coach_coaches_for() {
        given().queryParam("day", DAY).when().get("/api/agenda").then().statusCode(200)
                .body("instructor.id", equalToString(AT_LUISA),
                        "businesses.id", contains("luisa-castaneda", "francois-marques"),
                        "businesses.name", contains("luisa-castaneda", "François Marques"),
                        "sessions.title", contains("Small group HIIT", "Zumba Gold"),
                        "sessions.business.id", contains("francois-marques", "luisa-castaneda"),
                        "sessions[0].participants.name", contains("Nora Fischer"));
        given().when().get("/api/me").then().statusCode(200)
                .body("businesses.id", contains("luisa-castaneda", "francois-marques"));
    }

    @Test
    @TestSecurity(user = "lea", augmentors = BusinessRoles.class)
    @OidcSecurity(claims = {@Claim(key = "sub", value = LEA), @Claim(key = "organization", type = ClaimType.JSON_OBJECT, value = BOTH)})
    void who_came_is_told_to_the_session_s_business() {
        wiremock.register(of("francois-marques", get(urlPathEqualTo("/sessions/%s/details".formatted(HIIT))))
                .willReturn(okJson("{\"session\":{\"id\":\"%s\"},\"instructor\":{\"id\":\"%s\",\"name\":\"Léa\"}}".formatted(HIIT, AT_FRANCOIS))));
        wiremock.register(of("francois-marques", put(urlPathEqualTo("/sessions/%s/bookings/%s/attendance".formatted(HIIT, NORA))))
                .willReturn(okJson("{\"participant\":{\"id\":\"%s\"},\"status\":\"DONE\",\"attendance\":\"ATTENDED\"}".formatted(NORA))));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"attendance\":\"ATTENDED\"}")
                .queryParam("business", "francois-marques")
                .when().put("/api/agenda/sessions/{s}/participants/{p}/attendance", HIIT, NORA)
                .then().statusCode(200).body("attendance", org.hamcrest.Matchers.equalTo("ATTENDED"));
        wiremock.verifyThat(putRequestedFor(urlPathEqualTo("/sessions/%s/bookings/%s/attendance".formatted(HIIT, NORA)))
                .withHeader("X-PTA-Tenant", equalTo("francois-marques")).withRequestBody(equalToJson("{\"attendance\":\"ATTENDED\"}")));

        // a business she does not coach for
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"attendance\":\"ATTENDED\"}")
                .queryParam("business", "elsewhere")
                .when().put("/api/agenda/sessions/{s}/participants/{p}/attendance", HIIT, NORA)
                .then().statusCode(404);
        wiremock.verifyThat(1, putRequestedFor(urlPathMatching("/sessions/.*/attendance")));
    }

    @Test
    @TestSecurity(user = "lea", augmentors = BusinessRoles.class)
    @OidcSecurity(claims = {@Claim(key = "sub", value = LEA), @Claim(key = "organization", type = ClaimType.JSON_OBJECT,
            value = "{\"francois-marques\": {\"groups\": [\"/coach\"]}}")})
    void not_a_coach_of_this_business_is_not_let_in_here() {
        // her agenda is at her businesses' workspaces
        given().queryParam("day", DAY).when().get("/api/agenda").then().statusCode(403);
        given().when().get("/api/me").then().statusCode(200).body("coach", org.hamcrest.Matchers.equalTo(false));
    }

    private static org.hamcrest.Matcher<Object> equalToString(String value) {
        return org.hamcrest.Matchers.hasToString(value);
    }
}
