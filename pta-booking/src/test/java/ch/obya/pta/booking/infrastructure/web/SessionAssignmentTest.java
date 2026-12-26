package ch.obya.pta.booking.infrastructure.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.ArticleStore;
import ch.obya.pta.booking.domain.vo.Format;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
import static ch.obya.pta.booking.Tenancy.as;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Sessions planned without an instructor, given one later. */
@QuarkusTest
class SessionAssignmentTest {

    static final String LEA = "60000000-0000-0000-0000-000000000001";
    static final String MARCO = SessionManagementTest.MARCO;

    @InjectMock
    ArticleStore articleStore;

    /** A Monday far from the other tests' sessions. */
    private static LocalDate monday(int weeks) {
        return LocalDate.now().plusWeeks(weeks).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
    }

    private static Map<String, Object> session(LocalDate day, String start, String stop, String instructor) {
        var values = new HashMap<String, Object>();
        values.put("articleId", SessionManagementTest.MOBILITY);
        values.put("title", "Mobility " + start);
        values.put("day", day.toString());
        values.put("start", start);
        values.put("stop", stop);
        values.put("location", "Studio");
        values.put("instructorId", instructor);
        return values;
    }

    private static String create(LocalDate day, String start, String stop, String instructor) {
        return as(FRANCOIS).contentType(ContentType.JSON).body(session(day, start, stop, instructor))
                .when().post("/sessions").then().statusCode(201).extract().path("id");
    }

    private static List<String> weekly(LocalDate first, int count) {
        var days = IntStream.range(0, count).mapToObj(i -> first.plusWeeks(i).toString()).toList();
        return as(FRANCOIS).contentType(ContentType.JSON).body(Map.of("session", session(first, "09:00:00", "10:00:00", null), "days", days))
                .when().post("/sessions/series").then().statusCode(201).extract().path("id");
    }

    private static ValidatableResponse assign(String id, String instructor, boolean following, boolean refuseBusy) {
        var body = new HashMap<String, Object>();
        body.put("instructorId", instructor);
        return as(FRANCOIS).contentType(ContentType.JSON).body(body).queryParam("following", following).queryParam("refuseBusy", refuseBusy)
                .when().put("/sessions/{id}/instructor", id).then();
    }

    private static ValidatableResponse instructorOf(String id, org.hamcrest.Matcher<?> name) {
        return as(FRANCOIS).when().get("/sessions/{id}/details", id).then().statusCode(200).body("instructor.name", name);
    }

    @Test
    void a_session_gets_its_instructor_later_or_loses_them() {
        var id = create(monday(70), "09:00:00", "10:00:00", null);
        assign(id, MARCO, false, true).statusCode(200).body("id", contains(id), "instructor", contains("Marco Rossi"));
        instructorOf(id, equalTo("Marco Rossi"));
        assign(id, null, false, true).statusCode(200);
        instructorOf(id, nullValue());
        assign(id, java.util.UUID.randomUUID().toString(), false, true).statusCode(400);
        as(LUISA).contentType(ContentType.JSON).body(Map.of()).when().put("/sessions/{id}/instructor", id).then().statusCode(404);
    }

    @Test
    void the_following_ones_get_them_too_but_one_led_by_somebody_else() {
        var ids = weekly(monday(72), 4);
        assign(ids.get(2), LEA, false, true).statusCode(200);
        assign(ids.get(1), MARCO, true, true).statusCode(200).body("id", contains(ids.get(1), ids.get(3)));
        instructorOf(ids.get(0), nullValue());
        instructorOf(ids.get(2), equalTo("Léa Dubois"));
        instructorOf(ids.get(3), equalTo("Marco Rossi"));

        // the same when the whole session is changed
        var changed = session(monday(72).plusWeeks(1), "09:00:00", "10:00:00", null);
        as(FRANCOIS).contentType(ContentType.JSON).body(changed).queryParam("following", true)
                .when().put("/sessions/{id}", ids.get(1)).then().statusCode(200);
        instructorOf(ids.get(2), equalTo("Léa Dubois"));
        instructorOf(ids.get(3), nullValue());
    }

    @Test
    void an_instructor_leading_another_session_then_is_refused_unless_insisted() {
        var first = monday(80);
        var ids = weekly(first, 3);
        var other = create(first.plusWeeks(1), "09:30:00", "10:30:00", MARCO);
        // one right after is no clash
        create(first, "10:00:00", "11:00:00", MARCO);

        assign(ids.get(0), MARCO, false, true).statusCode(200);
        assign(ids.get(0), null, false, true).statusCode(200);
        assign(ids.get(0), MARCO, true, true).statusCode(409)
                .body("code", equalTo("InstructorBusy"), "clashes", hasSize(1), "clashes[0].id", equalTo(other),
                        "clashes[0].title", equalTo("Mobility 09:30:00"), "clashes[0].day", equalTo(first.plusWeeks(1).toString()),
                        "clashes[0].start", equalTo("09:30"));
        // none was assigned
        instructorOf(ids.get(0), nullValue());
        assign(ids.get(0), MARCO, true, false).statusCode(200).body("id", equalTo(ids));

        // known: another change of the session is not refused again, a new time is
        var changed = session(first.plusWeeks(1), "09:00:00", "10:00:00", MARCO);
        changed.put("note", "Bring a mat");
        as(FRANCOIS).contentType(ContentType.JSON).body(changed).queryParam("refuseBusy", true)
                .when().put("/sessions/{id}", ids.get(1)).then().statusCode(200);
        changed.put("start", "09:15:00");
        as(FRANCOIS).contentType(ContentType.JSON).body(changed).queryParam("refuseBusy", true)
                .when().put("/sessions/{id}", ids.get(1)).then().statusCode(409);
        // a new session too
        as(FRANCOIS).contentType(ContentType.JSON).body(session(first, "10:30:00", "11:30:00", MARCO)).queryParam("refuseBusy", true)
                .when().post("/sessions").then().statusCode(409);
    }

    @Test
    void a_session_blocks_appointments_with_its_instructor_only() {
        when(articleStore.appointmentOf(any())).thenReturn(Uni.createFrom().item(new ArticleStore.AppointmentTerms(
                "Personal training", Duration.ofHours(1), Set.of(Format.GYM), 1)));
        when(articleStore.cancellationHoursOf(any())).thenReturn(Uni.createFrom().item(24));
        var day = monday(90);
        var id = create(day, "09:00:00", "10:00:00", null);
        // Léa, the seeded coach taking appointments, is free until the session is hers
        slots(day).body("start", hasItem(org.hamcrest.Matchers.startsWith(day + "T09:00")));
        assign(id, LEA, false, true).statusCode(200);
        slots(day).body("start", not(hasItem(org.hamcrest.Matchers.startsWith(day + "T09:00"))));
    }

    private static ValidatableResponse slots(LocalDate day) {
        return as(FRANCOIS).queryParam("article", "10000000-0000-0000-0000-000000000001").queryParam("format", "GYM")
                .queryParam("from", day.toString()).queryParam("to", day.toString())
                .when().get("/appointments/slots").then().statusCode(200);
    }
}
