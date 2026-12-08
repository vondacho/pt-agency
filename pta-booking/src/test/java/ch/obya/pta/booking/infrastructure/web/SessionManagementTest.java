package ch.obya.pta.booking.infrastructure.web;

import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.as;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/** Scheduling and changing sessions, with the real service and storage (seeded). */
@QuarkusTest
class SessionManagementTest {

    @jakarta.inject.Inject
    ch.obya.pta.booking.domain.repository.SessionRepository sessions;

    @jakarta.inject.Inject
    ch.obya.pta.common.tenant.Tenants tenants;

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
        String id = as(FRANCOIS).contentType(ContentType.JSON).body(session(day, 2, 8))
                .when().post("/sessions")
                .then().statusCode(201)
                .body("title", equalTo("Mobility & stretching"), "maxSeats", equalTo(8), "bookedSeats", equalTo(0))
                .extract().path("id");

        as(FRANCOIS).when().get("/sessions/{id}/details", id)
                .then().statusCode(200)
                .body("instructor.name", equalTo("Marco Rossi"), "venue.name", equalTo("PT Agency studio"), "note", equalTo("Bring a mat"));

        var changed = session(day.plusDays(1), null, null);
        changed.put("title", "Mobility (evening)");
        changed.put("note", null);
        as(FRANCOIS).contentType(ContentType.JSON).body(changed)
                .when().put("/sessions/{id}", id)
                .then().statusCode(200)
                .body("title", equalTo("Mobility (evening)"), "day", equalTo(day.plusDays(1).toString()), "maxSeats", nullValue());

        as(FRANCOIS).when().get("/sessions/{id}/details", id).then().statusCode(200).body("note", nullValue());
    }

    @Test
    void the_quota_cannot_go_below_the_booked_seats() {
        // seeded small group on day +1: five seats booked
        var full = "00000000-0000-0000-0000-000000000002";
        var values = session(LocalDate.now().plusDays(1), 2, 3);
        values.put("title", "Small group HIIT");
        as(FRANCOIS).contentType(ContentType.JSON).body(values)
                .when().put("/sessions/{id}", full)
                .then().statusCode(409).body("code", equalTo("QuotaBelowBookings"));
    }

    @Test
    void a_session_needs_its_article_title_and_time_slot() {
        var noArticle = session(LocalDate.now().plusDays(41), 1, 2);
        noArticle.remove("articleId");
        as(FRANCOIS).contentType(ContentType.JSON).body(noArticle).when().post("/sessions").then().statusCode(400);

        var noDay = session(LocalDate.now().plusDays(41), 1, 2);
        noDay.remove("day");
        as(FRANCOIS).contentType(ContentType.JSON).body(noDay).when().post("/sessions").then().statusCode(400);

        var backwards = session(LocalDate.now().plusDays(41), 1, 2);
        backwards.put("stop", "16:00:00");
        as(FRANCOIS).contentType(ContentType.JSON).body(backwards).when().post("/sessions").then().statusCode(400);
    }

    @Test
    void unknown_session_cannot_be_changed() {
        as(FRANCOIS).contentType(ContentType.JSON).body(session(LocalDate.now().plusDays(42), 1, 2))
                .when().put("/sessions/{id}", java.util.UUID.randomUUID())
                .then().statusCode(404);
    }

    @Test
    void instructors_and_venues_are_listed_for_the_forms() {
        as(FRANCOIS).when().get("/instructors").then().statusCode(200)
                .body("name", hasItems("Léa Dubois", "Marco Rossi"), "[0].id", notNullValue());
        as(FRANCOIS).when().get("/venues").then().statusCode(200)
                .body("name", hasItems("Parc de Milan", "PT Agency studio"));
    }

    @Test
    void a_higher_maximum_gives_seats_to_the_waiting_list_first_in_first_out() {
        // a full session (one seat) with two participants waiting, the first having booked first
        var day = LocalDate.now().plusDays(43);
        var id = ch.obya.pta.booking.domain.vo.SessionId.create();
        var at = java.time.Instant.parse("2026-11-01T08:00:00Z");
        java.util.function.BiFunction<String, Object[], ch.obya.pta.booking.domain.entity.Booking> booking = (participant, statusAndMinute) ->
                ch.obya.pta.booking.domain.entity.Booking.of(
                        new ch.obya.pta.booking.domain.vo.BookingId(id, new ch.obya.pta.booking.domain.vo.ParticipantId(java.util.UUID.fromString(participant))),
                        new ch.obya.pta.booking.domain.vo.SubscriptionId(java.util.UUID.randomUUID()),
                        (ch.obya.pta.booking.domain.entity.Booking.Status) statusAndMinute[0], at.plusSeconds(60L * (int) statusAndMinute[1]));
        var seated = "a0000000-0000-0000-0000-000000000001";
        var first = "a0000000-0000-0000-0000-000000000002";
        var second = "a0000000-0000-0000-0000-000000000003";
        var bookings = new java.util.LinkedHashSet<ch.obya.pta.booking.domain.entity.Booking>();
        bookings.add(booking.apply(seated, new Object[]{ch.obya.pta.booking.domain.entity.Booking.Status.DONE, 0}));
        bookings.add(booking.apply(second, new Object[]{ch.obya.pta.booking.domain.entity.Booking.Status.WAITING, 30}));
        bookings.add(booking.apply(first, new Object[]{ch.obya.pta.booking.domain.entity.Booking.Status.WAITING, 20}));
        var session = new ch.obya.pta.booking.domain.aggregate.Session(id, new ch.obya.pta.booking.domain.vo.ArticleId(java.util.UUID.fromString(MOBILITY)),
                "Mobility & stretching", new ch.obya.pta.booking.domain.aggregate.Session.TimeSlot(day, java.time.LocalTime.of(17, 0),
                java.time.LocalTime.of(18, 0), java.time.Duration.ofHours(1)), new ch.obya.pta.booking.domain.vo.Location("Studio A"),
                ch.obya.pta.common.domain.vo.Quota.of(1, 1), bookings);
        tenants.run(ch.obya.pta.common.tenant.TenantId.of(FRANCOIS), () -> sessions.save(session)).await().indefinitely();

        as(FRANCOIS).contentType(ContentType.JSON).body(session(day, 1, 2))
                .when().put("/sessions/{id}", id.id())
                .then().statusCode(200)
                .body("bookedSeats", equalTo(2), "waitlisted", equalTo(1));

        as(FRANCOIS).when().get("/sessions/{id}/bookings", id.id())
                .then().statusCode(200)
                .body("find { it.participant.id == '%s' }.status".formatted(first), equalTo("DONE"),
                        "find { it.participant.id == '%s' }.status".formatted(second), equalTo("WAITING"),
                        "find { it.participant.id == '%s' }.bookedAt".formatted(second), equalTo("2026-11-01T08:30:00Z"));
    }
}
