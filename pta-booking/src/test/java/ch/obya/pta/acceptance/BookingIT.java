package ch.obya.pta.acceptance;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.specification.RequestSpecification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

/**
 * pta-booking as it is deployed: the planning, the bookings and what it tells the other services on NATS, the trainings by
 * appointment and the equipment. pta-customer and pta-shopping are played by Microcks.
 */
@QuarkusIntegrationTest
@TestProfile(AsDeployed.class)
@QuarkusTestResource(value = MicrocksResource.class, restrictToAnnotatedClass = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BookingIT {

    DevServicesContext services;

    private static final String STUDIO = UUID.randomUUID().toString();
    private static final String LEA = UUID.randomUUID().toString();
    private static final String MATS = UUID.randomUUID().toString();
    private static final Map<String, String> BY_LEA = Map.of("role", "COACH", "id", "account-1", "name", "Léa");
    private static final LocalDate MONDAY = LocalDate.now().plusWeeks(1).with(TemporalAdjusters.next(DayOfWeek.MONDAY));

    private static RequestSpecification fabien() {
        return AsDeployed.calledBy("pta-backoffice-portal", "fabien-gerard").contentType("application/json");
    }

    private static Map<String, Object> bootcamp(LocalDate day, int seats) {
        return new HashMap<>(Map.of("articleId", World.BOOTCAMP, "title", "Bootcamp", "day", day.toString(), "start", "18:00", "stop", "19:00",
                "location", "City park", "maxSeats", seats, "venueId", STUDIO, "instructorId", LEA));
    }

    private static String plan(Map<String, Object> session) {
        return fabien().body(session).post("/sessions").then().statusCode(201).extract().path("id");
    }

    private List<String> toldOf(String person) {
        return BookingStream.said(services).stream().filter(m -> World.id(person).equals(m.getString("participant"))).map(m -> m.getString("type")).toList();
    }

    @Test
    @Order(1)
    void a_venue_and_a_coach_are_registered() {
        fabien().body(Map.of("name", "Studio Lausanne", "address", "Rue du Lac 1, 1003 Lausanne", "country", "CH",
                "position", Map.of("latitude", 46.5147, "longitude", 6.6219))).put("/venues/{id}", STUDIO).then().statusCode(201);
        fabien().get("/venues").then().statusCode(200).body("position.latitude", contains(46.5147f));

        fabien().body(Map.of("name", "Léa Dubois", "account", "account-1")).put("/instructors/{id}", LEA).then().statusCode(201);
        fabien().body(Map.of("scores", Map.of(World.BOOTCAMP, 4))).put("/instructors/{id}/ratings", LEA).then().statusCode(200);
        fabien().get("/ratings").then().statusCode(200).body("size()", equalTo(1));
    }

    @Test
    @Order(2)
    void a_class_is_booked_with_a_waiting_list_and_the_others_are_told() {
        var session = plan(bootcamp(MONDAY, 1));
        fabien().post("/sessions/{id}/bookings/{person}", session, World.id("Alice")).then().statusCode(201);
        fabien().post("/sessions/{id}/bookings/{person}", session, World.id("Nora")).then().statusCode(201);
        fabien().get("/sessions/{id}/bookings", session).then().statusCode(200).body("status", hasItem("WAITING"));
        assertThat(toldOf("Alice")).contains("SessionBooked", "SubscriptionCharged");
        assertThat(toldOf("Nora")).contains("ParticipantWaitlisted").doesNotContain("SubscriptionCharged");

        fabien().delete("/sessions/{id}/bookings/{person}", session, World.id("Alice")).then().statusCode(204);
        assertThat(toldOf("Alice")).contains("BookingCancelled", "SubscriptionCredited");
        assertThat(toldOf("Nora")).contains("SubscriptionCharged", "ClientNews");
    }

    @Test
    @Order(3)
    void a_series_is_moved_then_cancelled_and_its_clients_are_told() {
        var sessions = fabien().body(Map.of("session", bootcamp(MONDAY.plusDays(1), 10), "days",
                List.of(MONDAY.plusDays(1).toString(), MONDAY.plusWeeks(1).plusDays(1).toString()))).post("/sessions/series")
                .then().statusCode(201).extract().<List<String>>path("id");
        fabien().post("/sessions/{id}/bookings/{person}", sessions.getLast(), World.id("Nora")).then().statusCode(201);

        var later = bootcamp(MONDAY.plusDays(2), 10);
        fabien().queryParam("following", true).body(later).put("/sessions/{id}", sessions.getFirst()).then().statusCode(200);
        fabien().get("/sessions/{id}", sessions.getLast()).then().statusCode(200).body("day", equalTo(MONDAY.plusWeeks(1).plusDays(2).toString()));

        fabien().queryParam("following", true).body(Map.of("word", "Sorry!")).post("/sessions/{id}/cancellation", sessions.getFirst()).then().statusCode(204);
        assertThat(BookingStream.said(services)).filteredOn(m -> "ClientNews".equals(m.getString("type")) && World.id("Nora").equals(m.getString("participant")))
                .extracting(m -> m.getString("news")).contains("MOVED", "CANCELLED");
    }

    @Test
    @Order(4)
    void a_training_is_booked_in_the_coachs_hours() {
        fabien().body(Map.of("week", List.of(Map.of("day", "FRIDAY", "from", "09:00", "to", "12:00")), "daysOff", List.of(),
                "bufferMinutes", 0, "noticeMinutes", 0, "stepMinutes", 60, "homeAreas", List.of())).put("/instructors/{id}/availability", LEA)
                .then().statusCode(200);
        var friday = MONDAY.plusDays(4);
        var training = Map.of("article", World.PERSONAL_TRAINING, "format", "REMOTE", "start", friday + "T10:00:00", "participant", World.id("Alice"));
        fabien().queryParam("article", World.PERSONAL_TRAINING).queryParam("format", "REMOTE").queryParam("from", friday.toString())
                .queryParam("to", friday.toString()).get("/appointments/slots").then().statusCode(200).body("start", hasItem(friday + "T10:00:00"));
        fabien().body(training).post("/appointments/holds").then().statusCode(201);
        fabien().body(training).post("/appointments/holds").then().statusCode(409).body("code", equalTo("SlotNotFree"));
    }

    @Test
    @Order(5)
    void equipment_is_counted_needed_by_a_class_and_reported_broken() {
        fabien().body(Map.of("name", "Mats", "lifeYears", 5)).put("/equipment/{id}", MATS).then().statusCode(201);
        fabien().body(Map.of("kind", "ADDED", "venue", STUDIO, "health", "GOOD", "quantity", 12, "bought", LocalDate.now().toString(), "price", 25.5, "by", BY_LEA))
                .post("/equipment/{id}/entries", MATS).then().statusCode(200);
        fabien().get("/equipment/{id}", MATS).then().statusCode(200).body("stock.quantity", contains(12));
        fabien().get("/equipment/{id}/entries", MATS).then().statusCode(200).body("kind", contains("ADDED"));

        fabien().body(Map.of("needs", List.of(Map.of("equipment", MATS, "quantity", 10, "per", "SESSION")))).put("/equipment-needs/{article}", World.BOOTCAMP)
                .then().statusCode(200);
        // begun at midnight: whatever the time, it has started
        var begun = bootcamp(LocalDate.now(), 10);
        begun.putAll(Map.of("start", "00:00", "stop", "23:59:59"));
        var today = plan(begun);
        fabien().post("/sessions/{id}/bookings/{person}", today, World.id("Nora")).then().statusCode(201);
        fabien().get("/equipment-needs/sessions/{id}", today).then().statusCode(200).body("name", contains("Mats"));

        var report = fabien().body(Map.of("equipment", MATS, "session", today, "problem", "DAMAGED", "quantity", 2, "note", "Torn", "by", BY_LEA))
                .post("/equipment-reports").then().statusCode(201).extract().<String>path("id");
        fabien().get("/equipment-reports").then().statusCode(200).body("id", contains(report));
        fabien().body(Map.of("by", BY_LEA)).post("/equipment-reports/{id}/settlement", report).then().statusCode(200);
        fabien().get("/equipment-reports").then().statusCode(200).body("id", not(hasItem(report)));
    }

    @Test
    @Order(6)
    void a_client_closes_their_account() {
        AsDeployed.calledBy("pta-customer", "fabien-gerard").get("/participants/{id}/closure", World.id("Alice")).then().statusCode(200);
    }

    /** Last: what the others wrote. */
    @Test
    @Order(Integer.MAX_VALUE)
    void every_kind_of_thing_kept_was_written() {
        AsDeployed.everyTableWasWritten(services);
    }
}
