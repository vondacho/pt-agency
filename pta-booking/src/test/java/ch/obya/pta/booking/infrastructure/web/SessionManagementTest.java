package ch.obya.pta.booking.infrastructure.web;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/** Scheduling and changing sessions, with the real service and MongoDB (seeded). */
@QuarkusTest
class SessionManagementTest {

    static final String MOBILITY = "10000000-0000-0000-0000-000000000004";
    static final String MARCO = "60000000-0000-0000-0000-000000000002";
    static final String STUDIO = "70000000-0000-0000-0000-000000000001";

    private static Map<String, Object> session(LocalDate day, Integer min, Integer max) {
        var values = new java.util.HashMap<String, Object>();
        values.put("articleId", MOBILITY);
        values.put("title", "Mobility & stretching");
        values.put("day", day.toString());
        values.put("start", "17:00:00");
        values.put("stop", "18:00:00");
        values.put("location", "Studio A");
        values.put("minSeats", min);
        values.put("maxSeats", max);
        values.put("instructorId", MARCO);
        values.put("venueId", STUDIO);
        values.put("note", "Bring a mat");
        return values;
    }

    @Test
    void a_scheduled_session_can_be_found_and_changed() {
        var day = LocalDate.now().plusDays(40);
        String id = given().contentType(ContentType.JSON).body(session(day, 2, 8))
                .when().post("/sessions")
                .then().statusCode(201)
                .body("title", equalTo("Mobility & stretching"), "maxSeats", equalTo(8), "bookedSeats", equalTo(0))
                .extract().path("id");

        given().when().get("/sessions/{id}/details", id)
                .then().statusCode(200)
                .body("instructor.name", equalTo("Marco Rossi"), "venue.name", equalTo("PT Agency studio"), "note", equalTo("Bring a mat"));

        var changed = session(day.plusDays(1), null, null);
        changed.put("title", "Mobility (evening)");
        changed.put("note", null);
        given().contentType(ContentType.JSON).body(changed)
                .when().put("/sessions/{id}", id)
                .then().statusCode(200)
                .body("title", equalTo("Mobility (evening)"), "day", equalTo(day.plusDays(1).toString()), "maxSeats", nullValue());

        given().when().get("/sessions/{id}/details", id).then().statusCode(200).body("note", nullValue());
    }

    @Test
    void the_quota_cannot_go_below_the_booked_seats() {
        // seeded small group on day +1: five seats booked
        var full = "00000000-0000-0000-0000-000000000002";
        var values = session(LocalDate.now().plusDays(1), 2, 3);
        values.put("title", "Small group HIIT");
        given().contentType(ContentType.JSON).body(values)
                .when().put("/sessions/{id}", full)
                .then().statusCode(409).body("code", equalTo("QuotaBelowBookings"));
    }

    @Test
    void a_session_needs_its_article_title_and_time_slot() {
        var noArticle = session(LocalDate.now().plusDays(41), 1, 2);
        noArticle.remove("articleId");
        given().contentType(ContentType.JSON).body(noArticle).when().post("/sessions").then().statusCode(400);

        var noDay = session(LocalDate.now().plusDays(41), 1, 2);
        noDay.remove("day");
        given().contentType(ContentType.JSON).body(noDay).when().post("/sessions").then().statusCode(400);

        var backwards = session(LocalDate.now().plusDays(41), 1, 2);
        backwards.put("stop", "16:00:00");
        given().contentType(ContentType.JSON).body(backwards).when().post("/sessions").then().statusCode(400);
    }

    @Test
    void unknown_session_cannot_be_changed() {
        given().contentType(ContentType.JSON).body(session(LocalDate.now().plusDays(42), 1, 2))
                .when().put("/sessions/{id}", java.util.UUID.randomUUID())
                .then().statusCode(404);
    }

    @Test
    void instructors_and_venues_are_listed_for_the_forms() {
        given().when().get("/instructors").then().statusCode(200)
                .body("name", hasItems("Léa Dubois", "Marco Rossi"), "[0].id", notNullValue());
        given().when().get("/venues").then().statusCode(200)
                .body("name", hasItems("Parc de Milan", "PT Agency studio"));
    }
}
