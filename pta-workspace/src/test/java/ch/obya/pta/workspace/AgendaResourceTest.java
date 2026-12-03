package ch.obya.pta.workspace;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;

/** The coach's day in the business (luisa-castaneda in the tests): their sessions with who comes, nobody else's. */
@QuarkusTest
@ConnectWireMock
class AgendaResourceTest {

    static final String LEA = "c0000000-0000-0000-0000-000000000001";
    static final String MARCO = "c0000000-0000-0000-0000-000000000002";
    static final String LEA_HERE = "61000000-0000-0000-0000-000000000002";
    static final String DAY = "2026-12-09";

    WireMock wiremock;

    @BeforeEach
    void services() {
        wiremock.resetToDefaultMappings();
        wiremock.register(get(urlPathEqualTo("/instructors")).withQueryParam("account", equalTo(LEA))
                .willReturn(okJson("[{\"id\":\"%s\",\"name\":\"Léa Dubois\"}]".formatted(LEA_HERE))));
        wiremock.register(get(urlPathEqualTo("/instructors")).withQueryParam("account", equalTo(MARCO)).willReturn(okJson("[]")));
        wiremock.register(get(urlPathEqualTo("/sessions")).withQueryParam("instructor", equalTo(LEA_HERE))
                .willReturn(okJson("""
                        [{"id":"01000000-0000-0000-0000-000000000003","title":"Zumba Gold","day":"%1$s","start":"10:00:00",
                          "stop":"11:00:00","location":"Salle de danse","minSeats":3,"maxSeats":15,"bookedSeats":2,
                          "waitlisted":1,"confirmed":false,"instructor":"Léa Dubois"},
                         {"id":"01000000-0000-0000-0000-000000000009","title":"Zumba Gold","day":"%1$s","start":"08:00:00",
                          "stop":"09:00:00","location":"Salle de danse","bookedSeats":0,"waitlisted":0,"confirmed":true}]
                        """.formatted(DAY))));
        wiremock.register(get(urlPathEqualTo("/sessions/01000000-0000-0000-0000-000000000003/bookings")).willReturn(okJson("""
                [{"participant":{"id":"21000000-0000-0000-0000-000000000003"},"status":"WAITING"},
                 {"participant":{"id":"21000000-0000-0000-0000-000000000001"},"status":"PREBOOKED"},
                 {"participant":{"id":"21000000-0000-0000-0000-000000000002"},"status":"DONE"}]""")));
        wiremock.register(get(urlPathEqualTo("/sessions/01000000-0000-0000-0000-000000000009/bookings")).willReturn(okJson("[]")));
        wiremock.register(get(urlPathEqualTo("/customers/21000000-0000-0000-0000-000000000001")).willReturn(okJson("""
                {"id":{"id":"21000000-0000-0000-0000-000000000001"},"firstName":{"content":"Camille"},
                 "lastName":{"content":"Roux"},"email":{"address":"camille@example.ch"},"phone":{"number":"+41 79 000 00 01"},
                 "notes":"Knee: no jumps"}""")));
        wiremock.register(get(urlPathEqualTo("/customers/21000000-0000-0000-0000-000000000002")).willReturn(okJson("""
                {"id":{"id":"21000000-0000-0000-0000-000000000002"},"firstName":{"content":"Sofia"},"lastName":{"content":"Mendes"}}""")));
        wiremock.register(get(urlPathEqualTo("/customers/21000000-0000-0000-0000-000000000003")).willReturn(notFound()));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = {@Claim(key = "sub", value = LEA), @Claim(key = "name", value = "Léa Dubois")})
    void the_coach_sees_their_sessions_of_the_day_with_who_comes() {
        given().queryParam("day", DAY).when().get("/api/agenda").then().statusCode(200)
                .body("day", org.hamcrest.Matchers.equalTo(DAY),
                        "instructor.id", org.hamcrest.Matchers.equalTo(LEA_HERE),
                        // in their order
                        "sessions.start", contains("08:00:00", "10:00:00"),
                        "sessions[0].participants", empty(),
                        // booked first, then the waiting list; one pta-customer cannot tell about keeps its booking
                        "sessions[1].participants.name", contains("Camille Roux", "Sofia Mendes", null),
                        "sessions[1].participants.status", contains("PREBOOKED", "DONE", "WAITING"),
                        "sessions[1].participants[0].phone", org.hamcrest.Matchers.equalTo("+41 79 000 00 01"),
                        "sessions[1].participants[0].notes", org.hamcrest.Matchers.equalTo("Knee: no jumps"));
        // the business's sessions of this coach only, appointments included
        wiremock.verifyThat(getRequestedFor(urlPathEqualTo("/sessions"))
                .withQueryParam("instructor", equalTo(LEA_HERE)).withQueryParam("from", equalTo(DAY))
                .withQueryParam("to", equalTo(DAY)).withQueryParam("appointments", equalTo("true"))
                .withHeader("X-PTA-Tenant", equalTo("luisa-castaneda")));
        wiremock.verifyThat(getRequestedFor(urlPathEqualTo("/customers/21000000-0000-0000-0000-000000000001"))
                .withHeader("X-PTA-Tenant", equalTo("luisa-castaneda")));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = {@Claim(key = "sub", value = LEA)})
    void me_names_the_coach_as_an_instructor_of_the_business() {
        given().when().get("/api/me").then().statusCode(200)
                .body("coach", org.hamcrest.Matchers.equalTo(true),
                        "instructor.id", org.hamcrest.Matchers.equalTo(LEA_HERE));
    }

    @Test
    @TestSecurity(user = "marco", roles = "coach")
    @OidcSecurity(claims = {@Claim(key = "sub", value = MARCO)})
    void a_coach_of_another_business_has_no_agenda_here() {
        given().when().get("/api/me").then().statusCode(200)
                .body("coach", org.hamcrest.Matchers.equalTo(true), "instructor", nullValue());
        given().queryParam("day", DAY).when().get("/api/agenda").then().statusCode(200)
                .body("instructor", nullValue(), "sessions", empty());
        wiremock.verifyThat(0, getRequestedFor(urlPathEqualTo("/sessions")));
    }

    @Test
    @TestSecurity(user = "lea", roles = "coach")
    @OidcSecurity(claims = {@Claim(key = "sub", value = LEA)})
    void the_day_defaults_to_today() {
        given().when().get("/api/agenda").then().statusCode(200)
                .body("day", org.hamcrest.Matchers.equalTo(LocalDate.now().toString()));
    }
}
