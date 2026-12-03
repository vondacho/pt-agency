package ch.obya.pta.booking.infrastructure.web;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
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

/** François and Luisa share pta-booking: neither sees nor touches the other's sessions, coaches, places or agendas. */
@QuarkusTest
class TenantIsolationTest {

    static final String FRANCOIS_SESSION = "00000000-0000-0000-0000-000000000006";
    static final String LUISA_SESSION = "01000000-0000-0000-0000-000000000001";
    static final String LEA = "60000000-0000-0000-0000-000000000001";
    static final String LUISA_COACH = "61000000-0000-0000-0000-000000000001";
    static final String FRANCOIS_PARTICIPANT = "20000000-0000-0000-0000-000000000004";

    @Test
    void each_business_lists_its_own_sessions() {
        var from = LocalDate.now().toString();
        var to = LocalDate.now().plusDays(14).toString();
        as(LUISA).queryParam("from", from).queryParam("to", to).when().get("/sessions")
                .then().statusCode(200)
                .body("title", everyItem(org.hamcrest.Matchers.startsWith("Zumba")), "id", hasItem(LUISA_SESSION));
        as(FRANCOIS).queryParam("from", from).queryParam("to", to).when().get("/sessions")
                .then().statusCode(200)
                .body("id", hasItem(FRANCOIS_SESSION), "id", not(hasItem(LUISA_SESSION)));
    }

    @Test
    void another_business_session_is_unknown_even_by_its_id() {
        as(LUISA).when().get("/sessions/{id}", FRANCOIS_SESSION).then().statusCode(404);
        as(LUISA).when().get("/sessions/{id}/details", FRANCOIS_SESSION).then().statusCode(404);
        as(LUISA).when().get("/sessions/{id}/bookings", FRANCOIS_SESSION).then().statusCode(404);
        as(LUISA).when().post("/sessions/{id}/bookings/{participant}", FRANCOIS_SESSION, FRANCOIS_PARTICIPANT)
                .then().statusCode(404);
        as(LUISA).when().delete("/sessions/{id}", FRANCOIS_SESSION).then().statusCode(404);

        as(FRANCOIS).when().get("/sessions/{id}", FRANCOIS_SESSION).then().statusCode(200);
    }

    @Test
    void each_business_has_its_own_coaches_and_places() {
        as(LUISA).when().get("/instructors").then().statusCode(200).body("name", org.hamcrest.Matchers.containsInAnyOrder("Léa Dubois", "Luisa Castañeda"));
        // Léa works for both, as two instructors: François's is not Luisa's
        as(LUISA).when().get("/instructors/{id}", LEA).then().statusCode(404);
        as(LUISA).when().get("/venues").then().statusCode(200).body("name", contains("Salle de danse"));
        as(FRANCOIS).when().get("/instructors/{id}", LUISA_COACH).then().statusCode(404);
        as(FRANCOIS).when().get("/instructors").then().statusCode(200).body("name", not(hasItem("Luisa Castañeda")));
    }

    @Test
    void another_business_agenda_is_neither_read_nor_changed() {
        as(LUISA).when().get("/instructors/{id}/availability", LEA).then().statusCode(404);
        as(LUISA).contentType("application/json").body("""
                        {"week":[],"daysOff":[],"bufferMinutes":0,"noticeMinutes":0,"stepMinutes":15,"homeAreas":[]}""")
                .when().put("/instructors/{id}/availability", LEA)
                .then().statusCode(404);
        as(FRANCOIS).when().get("/instructors/{id}/availability", LEA)
                .then().statusCode(200).body("bufferMinutes", equalTo(30));
    }

    @Test
    void a_participant_bookings_are_those_in_the_business_asked() {
        as(LUISA).when().get("/participants/{id}/bookings", FRANCOIS_PARTICIPANT).then().statusCode(200).body("", empty());
        as(FRANCOIS).when().get("/participants/{id}/bookings", FRANCOIS_PARTICIPANT).then().statusCode(200).body("", not(empty()));
    }

    @Test
    void a_call_without_business_is_refused() {
        given().when().get("/sessions").then().statusCode(400);
    }
}
