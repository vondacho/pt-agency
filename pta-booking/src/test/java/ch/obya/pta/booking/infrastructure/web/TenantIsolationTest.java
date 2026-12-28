package ch.obya.pta.booking.infrastructure.web;

import static ch.obya.pta.booking.Tenancy.FABIEN;
import static ch.obya.pta.booking.Tenancy.LUCIA;
import static ch.obya.pta.booking.Tenancy.as;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

/** Fabien and Lucia share pta-booking: neither sees nor touches the other's sessions, coaches, places or agendas. */
@QuarkusTest
class TenantIsolationTest {

    static final String FABIEN_SESSION = "00000000-0000-0000-0000-000000000006";
    static final String LUCIA_SESSION = "01000000-0000-0000-0000-000000000001";
    static final String LEA = "60000000-0000-0000-0000-000000000001";
    static final String LUCIA_COACH = "61000000-0000-0000-0000-000000000001";
    static final String FABIEN_PARTICIPANT = "20000000-0000-0000-0000-000000000004";

    @Test
    void each_business_lists_its_own_sessions() {
        var from = LocalDate.now().toString();
        var to = LocalDate.now().plusDays(14).toString();
        as(LUCIA).queryParam("from", from).queryParam("to", to).when().get("/sessions")
                .then().statusCode(200)
                .body("title", everyItem(org.hamcrest.Matchers.startsWith("Zumba")), "id", hasItem(LUCIA_SESSION));
        as(FABIEN).queryParam("from", from).queryParam("to", to).when().get("/sessions")
                .then().statusCode(200)
                .body("id", hasItem(FABIEN_SESSION), "id", not(hasItem(LUCIA_SESSION)));
    }

    @Test
    void another_business_session_is_unknown_even_by_its_id() {
        as(LUCIA).when().get("/sessions/{id}", FABIEN_SESSION).then().statusCode(404);
        as(LUCIA).when().get("/sessions/{id}/details", FABIEN_SESSION).then().statusCode(404);
        as(LUCIA).when().get("/sessions/{id}/bookings", FABIEN_SESSION).then().statusCode(404);
        as(LUCIA).when().post("/sessions/{id}/bookings/{participant}", FABIEN_SESSION, FABIEN_PARTICIPANT)
                .then().statusCode(404);
        as(LUCIA).when().delete("/sessions/{id}", FABIEN_SESSION).then().statusCode(404);

        as(FABIEN).when().get("/sessions/{id}", FABIEN_SESSION).then().statusCode(200);
    }

    @Test
    void each_business_has_its_own_coaches_and_places() {
        as(LUCIA).when().get("/instructors").then().statusCode(200).body("name", org.hamcrest.Matchers.containsInAnyOrder("Léa Dubois", "Lucia Núñez"));
        // Léa works for both, as two instructors: Fabien's is not Lucia's
        as(LUCIA).when().get("/instructors/{id}", LEA).then().statusCode(404);
        as(LUCIA).when().get("/venues").then().statusCode(200).body("name", contains("Salle de danse"));
        as(FABIEN).when().get("/instructors/{id}", LUCIA_COACH).then().statusCode(404);
        as(FABIEN).when().get("/instructors").then().statusCode(200).body("name", not(hasItem("Lucia Núñez")));
    }

    @Test
    void another_business_agenda_is_neither_read_nor_changed() {
        as(LUCIA).when().get("/instructors/{id}/availability", LEA).then().statusCode(404);
        as(LUCIA).contentType("application/json").body("""
                        {"week":[],"daysOff":[],"bufferMinutes":0,"noticeMinutes":0,"stepMinutes":15,"homeAreas":[]}""")
                .when().put("/instructors/{id}/availability", LEA)
                .then().statusCode(404);
        as(FABIEN).when().get("/instructors/{id}/availability", LEA)
                .then().statusCode(200).body("bufferMinutes", equalTo(30));
    }

    @Test
    void a_participant_bookings_are_those_in_the_business_asked() {
        as(LUCIA).when().get("/participants/{id}/bookings", FABIEN_PARTICIPANT).then().statusCode(200).body("", empty());
        as(FABIEN).when().get("/participants/{id}/bookings", FABIEN_PARTICIPANT).then().statusCode(200).body("", not(empty()));
    }

    @Test
    void a_call_without_business_is_refused() {
        given().when().get("/sessions").then().statusCode(400);
    }
}
