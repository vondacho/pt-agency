package ch.obya.pta.backoffice;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

@QuarkusTest
@ConnectWireMock
@TestSecurity(user = "dana", roles = "staff")
class SessionResourceTest {

    static final String SESSION = "00000000-0000-0000-0000-000000000002";
    static final String HIIT = "10000000-0000-0000-0000-000000000002";
    static final String MARCO = "60000000-0000-0000-0000-000000000002";
    static final String STUDIO = "70000000-0000-0000-0000-000000000001";
    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    static final String BOB = "20000000-0000-0000-0000-00000000000b";
    static final String CAROL = "20000000-0000-0000-0000-00000000000c";

    WireMock wiremock;

    static String session(String day) {
        return """
                {"id":"%s","title":"Small group HIIT","day":"%s","start":"18:00:00","stop":"19:00:00","location":"Studio B",
                 "minSeats":2,"maxSeats":5,"bookedSeats":1,"availableSeats":4,"waitlisted":1,"confirmed":false,"instructor":"Marco Rossi"}"""
                .formatted(SESSION, day);
    }

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
    }

    @Test
    void a_session_comes_with_its_form_values_and_its_bookings_named() {
        var day = LocalDate.now().plusDays(1).toString();
        wiremock.register(get(urlPathEqualTo("/sessions/%s/details".formatted(SESSION))).willReturn(okJson("""
                {"session":%s,"articleId":"%s","instructor":{"id":"%s","name":"Marco Rossi"},"venue":{"id":"%s","name":"PT Agency studio"},
                 "note":"Core strength"}""".formatted(session(day), HIIT, MARCO, STUDIO))));
        wiremock.register(get(urlPathEqualTo("/sessions/%s/bookings".formatted(SESSION))).willReturn(okJson("""
                [{"session":{"id":"%s"},"participant":{"id":"%s"},"status":"WAITING","bookedAt":"2026-11-02T08:00:00Z"},
                 {"session":{"id":"%s"},"participant":{"id":"%s"},"status":"DONE","bookedAt":"2026-11-01T08:00:00Z"},
                 {"session":{"id":"%s"},"participant":{"id":"%s"},"status":"WAITING","bookedAt":"2026-11-01T09:00:00Z"}]"""
                .formatted(SESSION, BOB, SESSION, ALICE, SESSION, CAROL))));
        wiremock.register(get(urlPathEqualTo("/customers")).willReturn(okJson("""
                [{"id":{"id":"%s"},"firstName":{"content":"Alice"},"lastName":{"content":"Martin"}},
                 {"id":{"id":"%s"},"firstName":{"content":"Bob"},"lastName":{"content":"Keller"}},
                 {"id":{"id":"%s"},"firstName":{"content":"Carol"},"lastName":{"content":"Weiss"}}]""".formatted(ALICE, BOB, CAROL))));

        given().when().get("/api/sessions/{id}", SESSION).then().statusCode(200)
                .body("session.title", equalTo("Small group HIIT"), "articleId", equalTo(HIIT), "instructorId", equalTo(MARCO),
                        "venueId", equalTo(STUDIO), "note", equalTo("Core strength"),
                        // the seats, then the waiting list first in first: Carol booked before Bob
                        "bookings.participantName", contains("Alice Martin", "Carol Weiss", "Bob Keller"),
                        "bookings.status", contains("DONE", "WAITING", "WAITING"),
                        "bookings.position", contains(null, 1, 2));
    }

    @Test
    void a_new_session_is_checked_then_scheduled() {
        var day = LocalDate.now().plusDays(10).toString();
        wiremock.register(post(urlPathEqualTo("/sessions")).willReturn(okJson(session(day)).withStatus(201)));
        var body = """
                {"articleId":"%s","title":" Small group HIIT ","day":"%s","start":"18:00:00","stop":"19:00:00","location":"Studio B",
                 "minSeats":2,"maxSeats":5,"instructorId":"%s","venueId":"%s","note":" "}""".formatted(HIIT, day, MARCO, STUDIO);

        given().contentType("application/json").header("X-PTA-Request", "1").body(body)
                .when().post("/api/sessions").then().statusCode(201).body("id", equalTo(SESSION));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/sessions")).withRequestBody(equalToJson("""
                {"articleId":"%s","title":"Small group HIIT","day":"%s","start":"18:00:00","stop":"19:00:00","location":"Studio B",
                 "minSeats":2,"maxSeats":5,"instructorId":"%s","venueId":"%s"}""".formatted(HIIT, day, MARCO, STUDIO), true, true)));

        given().contentType("application/json").header("X-PTA-Request", "1")
                .body(body.replace("\"stop\":\"19:00:00\"", "\"stop\":\"17:00:00\""))
                .when().post("/api/sessions").then().statusCode(400).body("detail", equalTo("The session must end after it starts."));
    }

    @Test
    void the_quota_refused_by_booking_is_relayed_with_its_reason() {
        wiremock.register(put(urlPathEqualTo("/sessions/" + SESSION)).willReturn(aResponse().withStatus(409)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":409,\"code\":\"QuotaBelowBookings\",\"detail\":\"Session x: 5 seats are booked, the quota (3) cannot go below.\"}")));

        given().contentType("application/json").header("X-PTA-Request", "1")
                .body("""
                        {"title":"HIIT","day":"2026-12-01","start":"18:00:00","stop":"19:00:00","location":"Studio B","maxSeats":3}""")
                .when().put("/api/sessions/{id}", SESSION)
                .then().statusCode(409).body("detail", equalTo("Session x: 5 seats are booked, the quota (3) cannot go below."));
    }

    @Test
    void a_period_is_listed_in_chronological_order() {
        var day = LocalDate.now();
        wiremock.register(get(urlPathEqualTo("/sessions")).willReturn(okJson("[%s]".formatted(session(day.toString())))));
        given().queryParam("from", day.toString()).when().get("/api/sessions").then().statusCode(200).body("[0].instructor", equalTo("Marco Rossi"));
        wiremock.verifyThat(WireMock.getRequestedFor(urlPathEqualTo("/sessions"))
                .withQueryParam("from", WireMock.equalTo(day.toString())).withQueryParam("to", WireMock.equalTo(day.plusDays(6).toString())));
        given().queryParam("from", day.toString()).queryParam("to", day.minusDays(1).toString())
                .when().get("/api/sessions").then().statusCode(400);
    }
}
