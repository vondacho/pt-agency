package ch.obya.pta.booking.infrastructure.web;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
import static ch.obya.pta.booking.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;

import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.repository.EquipmentNeedRepository;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.EquipmentNeeds;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.infrastructure.data.DevSeed;
import ch.obya.pta.booking.infrastructure.data.EquipmentUsageJob;
import ch.obya.pta.booking.infrastructure.data.SeedWriter;
import ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

/** What the classes need of the equipment: what their sessions lack, what they used, and what coaches report. */
@QuarkusTest
class EquipmentPlanTest {

    static final String STUDIO = "71000000-0000-0000-0000-000000000001";
    static final List<String> VENUES = new ArrayList<>();
    static final String BY = "\"by\":{\"role\":\"STAFF\",\"id\":\"acct-1\",\"name\":\"Luisa\"}";
    static final LocalDate YESTERDAY = LocalDate.now().minusDays(1);

    @Inject
    SeedWriter seeds;

    @Inject
    EquipmentNeedRepository needs;

    @Inject
    EquipmentUsageJob job;

    @Inject
    Tenants tenants;

    /** Those added: other tests look at the business's own. */
    @AfterEach
    void leave() {
        VENUES.forEach(v -> as(LUISA).when().delete("/venues/{id}", v).then().statusCode(204));
        VENUES.clear();
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private static ValidatableResponse post(String path, String body) {
        return as(LUISA).contentType("application/json").body(body).when().post(path).then();
    }

    private static ValidatableResponse put(String path, String body) {
        return as(LUISA).contentType("application/json").body(body).when().put(path).then();
    }

    private static String venue(String name) {
        var id = id();
        VENUES.add(id);
        put("/venues/" + id, "{\"name\":\"" + name + "\",\"country\":\"CH\"}").statusCode(201);
        return id;
    }

    private static String kind(String name) {
        var id = id();
        put("/equipment/" + id, "{\"name\":\"" + name + "\"}").statusCode(201);
        return id;
    }

    /** @param venue null: no fixed place */
    private static void stock(String kind, String venue, String health, int quantity) {
        post("/equipment/" + kind + "/entries", "{\"kind\":\"ADDED\",\"health\":\"%s\",\"quantity\":%d,\"venue\":%s,%s}"
                .formatted(health, quantity, venue == null ? "null" : "\"" + venue + "\"", BY)).statusCode(200);
    }

    private static ValidatableResponse needs(String article, String kind, int quantity, String per) {
        return put("/equipment-needs/" + article, "{\"needs\":[{\"equipment\":\"%s\",\"quantity\":%d,\"per\":\"%s\"}]}".formatted(kind, quantity, per));
    }

    /** As told long ago. */
    private void neededSince(String article, String kind, int quantity, EquipmentNeeds.Per per, LocalDateTime since) {
        tenants.run(TenantId.of(LUISA), () -> needs.save(new EquipmentNeeds(new ArticleId(UUID.fromString(article)),
                List.of(new EquipmentNeeds.Need(UUID.fromString(kind), quantity, per, since))))).await().indefinitely();
    }

    private static SessionDocument session(String article, LocalDate day, String start, String stop, String venue, Integer min, Integer max) {
        var s = DevSeed.session(id(), article, "Zumba class", day, start, stop, 60, "Somewhere", 1, 1);
        s.quotaMin = min;
        s.quotaMax = max;
        s.tenantId = LUISA;
        s.venueId = venue;
        return s;
    }

    private static SessionDocument booked(SessionDocument session, int seats) {
        for (int i = 0; i < seats; i++) {
            var b = new SessionDocument.BookingDocument();
            b.participantId = id();
            b.subscriptionId = id();
            b.status = Booking.Status.DONE;
            session.bookings.add(b);
        }
        return session;
    }

    private void save(SessionDocument... sessions) {
        seeds.sessions(List.of(sessions)).await().indefinitely();
    }

    /** Session → how many short, of this kind. */
    private static Map<String, Integer> shortages(String kind, LocalDate day) {
        var all = as(LUISA).queryParam("from", day.toString()).queryParam("to", day.toString()).when().get("/equipment-shortages")
                .then().statusCode(200).extract().jsonPath();
        return all.<Map<String, Object>>getList("findAll { it.equipment == '%s' }".formatted(kind)).stream()
                .collect(java.util.stream.Collectors.toMap(s -> (String) s.get("session"), s -> (Integer) s.get("missing")));
    }

    private static List<Map<String, Object>> uses(String kind) {
        return as(LUISA).when().get("/equipment/{id}/entries", kind).then().statusCode(200).extract().jsonPath().getList("findAll { it.kind == 'USED' }");
    }

    @Test
    void a_class_tells_what_it_needs() {
        var article = id();
        var mats = kind("Mats");
        needs(article, mats, 1, "PARTICIPANT").statusCode(200).body("needs.quantity", contains(1));
        as(LUISA).when().get("/equipment-needs").then().body("article", hasItem(article));
        as(FRANCOIS).when().get("/equipment-needs").then().body("article", not(hasItem(article)));
        needs(article, id(), 1, "SESSION").statusCode(404);
        needs(article, mats, 0, "SESSION").statusCode(400);
        put("/equipment-needs/" + article, "{\"needs\":[{\"equipment\":\"%1$s\",\"quantity\":1,\"per\":\"SESSION\"},{\"equipment\":\"%1$s\",\"quantity\":2,\"per\":\"SESSION\"}]}"
                .formatted(mats)).statusCode(400);
        put("/equipment-needs/" + article, "{\"needs\":[{\"equipment\":\"%s\",\"quantity\":1}]}".formatted(mats)).statusCode(400);
        // another business neither replaces it nor learns of it
        as(FRANCOIS).contentType("application/json").body("{\"needs\":[{\"equipment\":\"80000000-0000-0000-0000-000000000001\",\"quantity\":1,\"per\":\"SESSION\"}]}")
                .when().put("/equipment-needs/{a}", article).then().statusCode(404);
        put("/equipment-needs/" + article, "{\"needs\":[]}").statusCode(200);
        as(LUISA).when().get("/equipment-needs").then().body("article", not(hasItem(article)));
    }

    @Test
    void sessions_at_the_same_time_share_what_a_venue_has() {
        var day = LocalDate.now().plusDays(50);
        var article = id();
        var mats = kind("Mats");
        stock(mats, STUDIO, "GOOD", 8);
        stock(mats, STUDIO, "WORN", 2);
        stock(mats, STUDIO, "TO_REPAIR", 20);
        needs(article, mats, 1, "PARTICIPANT").statusCode(200);
        var first = session(article, day, "10:00", "11:00", STUDIO, 1, 8);
        var overlapping = session(article, day, "10:30", "11:30", STUDIO, 1, 5);
        var after = session(article, day, "11:30", "12:30", STUDIO, 1, 10);
        var tooMany = session(article, day, "14:00", "15:00", STUDIO, 1, 12);
        // without a maximum, those who booked
        var open = booked(session(article, day, "16:00", "17:00", STUDIO, 1, null), 11);
        save(first, overlapping, after, tooMany, open);
        assertThat(shortages(mats, day)).isEqualTo(Map.of(first.id, 3, overlapping.id, 3, tooMany.id, 2, open.id, 1));
    }

    @Test
    void venues_share_what_has_no_fixed_place() {
        var day = LocalDate.now().plusDays(51);
        var article = id();
        var other = venue("Second studio");
        var balls = kind("Balls");
        stock(balls, STUDIO, "GOOD", 5);
        stock(balls, null, "GOOD", 4);
        needs(article, balls, 1, "PARTICIPANT").statusCode(200);
        var here = session(article, day, "10:00", "11:00", STUDIO, 1, 8);
        var there = session(article, day, "10:00", "11:00", other, 1, 3);
        var enough = session(article, day, "10:00", "11:00", venue("Third studio"), 1, null);
        var alone = session(article, day, "12:00", "13:00", null, 1, 4);
        save(here, there, enough, alone);
        // 3 more here, 3 there: 6 for 4
        assertThat(shortages(balls, day)).isEqualTo(Map.of(here.id, 2, there.id, 2));
        // an archived kind is no longer missed
        put("/equipment/" + balls, "{\"name\":\"Balls\",\"archived\":true}").statusCode(200);
        assertThat(shortages(balls, day)).isEmpty();
    }

    @Test
    void nothing_is_missed_for_remote_appointments_nor_in_the_past() {
        var day = LocalDate.now().plusDays(52);
        var article = id();
        var box = kind("Box");
        needs(article, box, 2, "SESSION").statusCode(200);
        var remote = session(article, day, "10:00", "11:00", null, 1, 1);
        remote.format = Format.REMOTE;
        remote.people = 2;
        var home = session(article, day, "10:00", "11:00", null, 1, 1);
        home.format = Format.HOME;
        home.people = 2;
        save(remote, home, session(article, YESTERDAY, "05:00", "06:00", null, 1, 5));
        assertThat(shortages(box, day)).isEqualTo(Map.of(home.id, 2));
        assertThat(shortages(box, YESTERDAY)).isEmpty();
        as(LUISA).queryParam("from", day.toString()).queryParam("to", day.plusDays(43).toString()).when().get("/equipment-shortages").then().statusCode(400);
    }

    @Test
    void the_sessions_held_write_what_they_used_once() {
        var article = id();
        var mats = kind("Mats");
        neededSince(article, mats, 2, EquipmentNeeds.Per.PARTICIPANT, YESTERDAY.minusDays(3).atTime(12, 0));
        var held = booked(session(article, YESTERDAY, "10:00", "11:00", STUDIO, 2, 10), 4);
        held.bookings.get(0).attendance = Booking.Attendance.ATTENDED;
        held.bookings.get(1).attendance = Booking.Attendance.NO_SHOW;
        held.bookings.get(2).status = Booking.Status.WAITING;
        var tooFew = booked(session(article, YESTERDAY, "12:00", "13:00", STUDIO, 3, 10), 2);
        var nobody = session(article, YESTERDAY, "14:00", "15:00", STUDIO, null, 10);
        var before = booked(session(article, YESTERDAY.minusDays(4), "10:00", "11:00", STUDIO, 1, 10), 3);
        var today = booked(session(article, LocalDate.now(), "00:00", "00:01", STUDIO, 1, 10), 3);
        save(held, tooFew, nobody, before, today);
        job.run().await().indefinitely();
        job.run().await().indefinitely();
        assertThat(uses(mats)).singleElement().satisfies(u -> assertThat(u).containsEntry("quantity", 4).containsEntry("session", held.id)
                .containsEntry("article", article).containsEntry("title", "Zumba class").containsEntry("venueName", "Salle de danse")
                .containsEntry("day", YESTERDAY.toString()).doesNotContainKey("by"));
        // what is told afterwards changes no line, and a class keeps since when it needs something
        needs(article, mats, 1, "PARTICIPANT").statusCode(200);
        save(booked(session(article, YESTERDAY, "16:00", "17:00", null, 1, 10), 3));
        job.run().await().indefinitely();
        assertThat(uses(mats)).extracting(u -> u.get("quantity")).containsExactlyInAnyOrder(4, 3);

        post("/equipment/" + mats + "/entries", "{\"kind\":\"USED\",\"quantity\":5,\"venue\":\"" + STUDIO + "\"," + BY + "}").statusCode(200);
        as(LUISA).when().get("/equipment/{id}/usage", mats).then().statusCode(200)
                .body("sessions", equalTo(2), "pieces", equalTo(12), "byHand", equalTo(1))
                .body("venues.pieces", contains(9, 3), "venues.name", contains("Salle de danse", null), "venues.sessions", contains(1, 1))
                .body("classes.id", contains(article), "classes.pieces", contains(7), "classes.name", contains("Zumba class"));
        as(LUISA).queryParam("to", YESTERDAY.minusDays(1).toString()).when().get("/equipment/{id}/usage", mats).then().body("sessions", equalTo(0), "venues", empty());
        as(FRANCOIS).when().get("/equipment/{id}/usage", mats).then().statusCode(404);
    }

    @Test
    void a_session_tells_what_it_needs_for_those_who_booked() {
        var article = id();
        var mats = kind("Mats");
        needs(article, mats, 1, "PARTICIPANT").statusCode(200);
        var s = booked(session(article, LocalDate.now().plusDays(53), "10:00", "11:00", STUDIO, 1, 10), 3);
        save(s);
        as(LUISA).when().get("/equipment-needs/sessions/{id}", s.id).then().statusCode(200).body("name", contains("Mats"), "quantity", contains(3));
        as(FRANCOIS).when().get("/equipment-needs/sessions/{id}", s.id).then().statusCode(404);
    }

    @Test
    void a_report_changes_no_count_until_it_is_settled() {
        var mats = kind("Mats");
        stock(mats, STUDIO, "GOOD", 5);
        var s = session(id(), YESTERDAY, "06:00", "07:00", STUDIO, 1, 10);
        save(s);
        var report = "{\"equipment\":\"%s\",\"session\":\"%s\",\"problem\":\"DAMAGED\",\"quantity\":2,\"note\":\" Torn \",\"by\":{\"role\":\"COACH\",\"id\":\"acct-2\",\"name\":\"Léa\"}}";
        var id = post("/equipment-reports", report.formatted(mats, s.id)).statusCode(201)
                .body("title", equalTo("Zumba class"), "day", equalTo(YESTERDAY.toString()), "venueName", equalTo("Salle de danse"), "note", equalTo("Torn")).extract().<String>path("id");
        post("/equipment-reports", report.formatted(id(), s.id)).statusCode(404);
        post("/equipment-reports", report.formatted(mats, id())).statusCode(404);
        as(LUISA).when().get("/equipment/{id}", mats).then().body("stock.health", contains("GOOD"));
        as(LUISA).when().get("/equipment-reports").then().body("id", hasItem(id));
        as(FRANCOIS).when().get("/equipment-reports").then().body("id", not(hasItem(id)));

        var settlement = "{\"change\":{\"kind\":\"HEALTH\",\"venue\":\"" + STUDIO + "\",\"health\":\"GOOD\",\"quantity\":%d,\"toHealth\":\"TO_REPAIR\",\"note\":\"Torn\"}," + BY + "}";
        // refused: the report stays open
        post("/equipment-reports/" + id + "/settlement", settlement.formatted(6)).statusCode(409).body("code", equalTo("NotEnoughEquipment"));
        as(LUISA).when().get("/equipment-reports").then().body("id", hasItem(id));
        post("/equipment-reports/" + id + "/settlement", settlement.formatted(2).replace("HEALTH", "MOVED")).statusCode(400);
        as(FRANCOIS).contentType("application/json").body("{" + BY + "}").when().post("/equipment-reports/{id}/settlement", id).then().statusCode(404);
        post("/equipment-reports/" + id + "/settlement", settlement.formatted(2)).statusCode(200).body("outcome", equalTo("HEALTH"));
        post("/equipment-reports/" + id + "/settlement", settlement.formatted(2)).statusCode(409).body("code", equalTo("EquipmentReportSettled"));
        as(LUISA).when().get("/equipment-reports").then().body("id", not(hasItem(id)));
        as(LUISA).when().get("/equipment/{id}/entries", mats).then().body("kind", contains("HEALTH", "ADDED"), "[0].note", equalTo("Torn"));
    }

    @Test
    void nothing_wrong_changes_nothing_and_a_kind_reported_is_kept() {
        var mats = kind("Mats");
        var s = session(id(), YESTERDAY, "06:00", "07:00", null, 1, 10);
        save(s);
        var id = post("/equipment-reports", "{\"equipment\":\"%s\",\"session\":\"%s\",\"problem\":\"MISSING\",\"quantity\":1,%s}".formatted(mats, s.id, BY))
                .statusCode(201).body("venueName", equalTo("Somewhere")).extract().<String>path("id");
        as(LUISA).when().delete("/equipment/{id}", mats).then().statusCode(409);
        post("/equipment-reports/" + id + "/settlement", "{" + BY + "}").statusCode(200).body("outcome", equalTo("NOTHING"));
        as(LUISA).when().get("/equipment/{id}/entries", mats).then().body("$", hasSize(0));
    }
}
