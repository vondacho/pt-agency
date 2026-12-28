package ch.obya.pta.booking.infrastructure.web;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.vo.BookingId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
import static ch.obya.pta.booking.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

/** Sessions scheduled together, one per date, then changed or cancelled alone or with the following ones. */
@QuarkusTest
class SessionSeriesTest {

    static final String LEA = "60000000-0000-0000-0000-000000000001";

    @jakarta.inject.Inject
    SessionRepository sessions;

    @jakarta.inject.Inject
    Tenants tenants;

    private static Map<String, Object> session() {
        var values = new HashMap<String, Object>();
        values.put("articleId", SessionManagementTest.MOBILITY);
        values.put("title", "Mobility");
        values.put("start", "17:00:00");
        values.put("stop", "18:00:00");
        values.put("maxSeats", 8);
        values.put("instructorId", SessionManagementTest.MARCO);
        values.put("venueId", SessionManagementTest.STUDIO);
        return values;
    }

    /** Weekly sessions from {@code first} on; their ids. */
    private static List<String> weekly(LocalDate first, int count) {
        var days = java.util.stream.IntStream.range(0, count).mapToObj(i -> first.plusWeeks(i).toString()).toList();
        return as(FRANCOIS).contentType(ContentType.JSON).body(Map.of("session", session(), "days", days))
                .when().post("/sessions/series").then().statusCode(201)
                .body("day", equalTo(days))
                .extract().path("id");
    }

    private static Map<String, Object> on(LocalDate day) {
        var values = session();
        values.put("day", day.toString());
        return values;
    }

    private static io.restassured.response.ValidatableResponse following(String id) {
        return as(FRANCOIS).when().get("/sessions/{id}/following", id).then().statusCode(200);
    }

    @Test
    void a_series_is_at_its_venue_and_each_session_knows_the_following_ones() {
        var first = LocalDate.now().plusDays(200);
        var ids = weekly(first, 3);
        as(FRANCOIS).when().get("/sessions/{id}/details", ids.get(1)).then().statusCode(200)
                .body("session.location", equalTo("PT Agency studio"), "instructor.name", equalTo("Marco Rossi"));
        following(ids.get(0)).body("id", equalTo(ids));
        following(ids.get(1)).body("id", equalTo(ids.subList(1, 3)));
        as(LUISA).when().get("/sessions/{id}/following", ids.get(0)).then().statusCode(404);
    }

    @Test
    void a_change_goes_to_the_following_ones_which_keep_what_was_arranged_for_them() {
        var first = LocalDate.now().plusDays(230);
        var ids = weekly(first, 4);
        // the third one alone: another coach
        var third = on(first.plusWeeks(2));
        third.put("instructorId", LEA);
        as(FRANCOIS).contentType(ContentType.JSON).body(third).when().put("/sessions/{id}", ids.get(2)).then().statusCode(200);

        // from the second one on: a day later, at noon, another title
        var second = on(first.plusWeeks(1).plusDays(1));
        second.put("title", "Mobility at noon");
        second.put("start", "12:00:00");
        second.put("stop", "12:45:00");
        as(FRANCOIS).contentType(ContentType.JSON).body(second).queryParam("following", true)
                .when().put("/sessions/{id}", ids.get(1)).then().statusCode(200).body("title", equalTo("Mobility at noon"));

        following(ids.get(0))
                .body("title", contains("Mobility", "Mobility at noon", "Mobility at noon", "Mobility at noon"),
                        "start", contains("17:00:00", "12:00:00", "12:00:00", "12:00:00"),
                        "day", contains(first.toString(), first.plusWeeks(1).plusDays(1).toString(),
                                first.plusWeeks(2).plusDays(1).toString(), first.plusWeeks(3).plusDays(1).toString()));
        as(FRANCOIS).when().get("/sessions/{id}/details", ids.get(2)).then().body("instructor.name", equalTo("Léa Dubois"));
        as(FRANCOIS).when().get("/sessions/{id}/details", ids.get(3)).then().body("instructor.name", equalTo("Marco Rossi"));
    }

    @Test
    void a_change_one_of_them_refuses_changes_none() {
        var first = LocalDate.now().plusDays(270);
        var ids = weekly(first, 3);
        seat(ids.get(2), 2);
        var smaller = on(first);
        smaller.put("maxSeats", 1);
        as(FRANCOIS).contentType(ContentType.JSON).body(smaller).queryParam("following", true)
                .when().put("/sessions/{id}", ids.get(0)).then().statusCode(409).body("code", equalTo("QuotaBelowBookings"));
        following(ids.get(0)).body("maxSeats", contains(8, 8, 8));
    }

    @Test
    void sessions_are_saved_together_or_not_at_all() {
        var ids = weekly(LocalDate.now().plusDays(300), 2);
        var both = run(() -> io.smallrye.mutiny.Uni.combine().all()
                .unis(sessions.findOne(SessionId.parse(ids.get(0))), sessions.findOne(SessionId.parse(ids.get(1)))).asTuple());
        // the second one is booked meanwhile
        seat(ids.get(1), 1);
        var read = List.of(both.getItem1(), both.getItem2());
        read.forEach(s -> s.modify().rename("Too late").done());
        assertThatThrownBy(() -> run(() -> sessions.saveAll(read))).hasMessageContaining("changed by another booking");
        following(ids.get(0)).body("title", contains("Mobility", "Mobility"), "bookedSeats", contains(0, 1));
    }

    @Test
    void sessions_are_removed_together_or_not_at_all() {
        var ids = weekly(LocalDate.now().plusDays(500), 2);
        var read = run(() -> sessions.findOne(SessionId.parse(ids.get(0)))
                .flatMap(one -> sessions.findOne(SessionId.parse(ids.get(1))).map(other -> List.of(one, other))));
        // the second one is booked meanwhile: that booking must not vanish unseen
        seat(ids.get(1), 1);
        assertThatThrownBy(() -> run(() -> sessions.removeAll(read))).hasMessageContaining("changed by another booking");
        following(ids.get(0)).body("bookedSeats", contains(0, 1));
    }

    @Test
    void the_following_ones_are_cancelled_the_earlier_ones_stay() {
        var ids = weekly(LocalDate.now().plusDays(330), 4);
        as(FRANCOIS).when().delete("/sessions/{id}", ids.get(3)).then().statusCode(204);
        following(ids.get(0)).body("id", equalTo(ids.subList(0, 3)));
        as(FRANCOIS).queryParam("following", true).when().delete("/sessions/{id}", ids.get(1)).then().statusCode(204);
        following(ids.get(0)).body("id", equalTo(ids.subList(0, 1)));
    }

    @Test
    void a_series_has_1_to_104_days_a_single_one_being_a_session_alone() {
        var first = LocalDate.now().plusDays(400);
        var id = weekly(first, 1).getFirst();
        following(id).body("", hasSize(1), "[0].series", nullValue());

        var tooMany = java.util.stream.IntStream.range(0, 105).mapToObj(i -> first.plusDays(i).toString()).toList();
        as(FRANCOIS).contentType(ContentType.JSON).body(Map.of("session", session(), "days", tooMany))
                .when().post("/sessions/series").then().statusCode(400).body("code", equalTo("SeriesInvalid"));
        as(FRANCOIS).contentType(ContentType.JSON).body(Map.of("session", session(), "days", List.of()))
                .when().post("/sessions/series").then().statusCode(400);
    }

    @Test
    void a_session_needs_a_location_or_a_venue_that_exists() {
        var nowhere = on(LocalDate.now().plusDays(420));
        nowhere.put("venueId", null);
        as(FRANCOIS).contentType(ContentType.JSON).body(nowhere).when().post("/sessions").then().statusCode(400);
        nowhere.put("venueId", java.util.UUID.randomUUID().toString());
        as(FRANCOIS).contentType(ContentType.JSON).body(nowhere).when().post("/sessions").then().statusCode(400);
    }

    /** Seats {@code count} participants. */
    private void seat(String id, int count) {
        var session = run(() -> sessions.findOne(SessionId.parse(id)));
        var bookings = new java.util.LinkedHashSet<Booking>();
        for (int i = 0; i < count; i++) {
            bookings.add(Booking.of(new BookingId(session.id(), new ParticipantId(java.util.UUID.randomUUID())),
                    new SubscriptionId(java.util.UUID.randomUUID()), Booking.Status.DONE, java.time.Instant.now().plusSeconds(i)));
        }
        var s = session.state();
        run(() -> sessions.save(session.id(), new Session.State(s.title(), s.slot(), s.location(), s.quota(), bookings,
                s.instructor(), s.venue(), s.note(), s.series())));
        assertThat(run(() -> sessions.findOne(session.id())).bookings()).hasSize(count);
    }

    private <T> T run(java.util.function.Supplier<io.smallrye.mutiny.Uni<T>> action) {
        return tenants.run(TenantId.of(FRANCOIS), action::get).await().indefinitely();
    }
}
