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
import static org.hamcrest.Matchers.nullValue;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;

/** The equipment a business owns: its counts by place and health, and its history. */
@QuarkusTest
class EquipmentResourceTest {

    static final String STUDIO = "71000000-0000-0000-0000-000000000001";

    private static String register(String name) {
        var id = UUID.randomUUID().toString();
        as(LUISA).contentType("application/json").body("{\"name\":\"" + name + "\"}")
                .when().put("/equipment/{id}", id).then().statusCode(201).body("stock", empty(), "archived", equalTo(false));
        return id;
    }

    private static ValidatableResponse happens(String id, String what) {
        return as(LUISA).contentType("application/json").body("""
                {%s,"by":{"role":"STAFF","id":"acct-1","name":"Luisa"}}""".formatted(what))
                .when().post("/equipment/{id}/entries", id).then();
    }

    private static int count(String id, String venue, String health) {
        return as(LUISA).when().get("/equipment/{id}", id).then().statusCode(200).extract().jsonPath()
                .getInt("stock.findAll { it.venue == %s && it.health == '%s' }.sum { it.quantity } ?: 0"
                        .formatted(venue == null ? "null" : "'" + venue + "'", health));
    }

    @Test
    void its_counts_follow_what_happens_to_it_and_its_history_tells_it() {
        var id = register("Mats");
        happens(id, "\"kind\":\"ADDED\",\"venue\":\"" + STUDIO + "\",\"health\":\"GOOD\",\"quantity\":12,\"note\":\" New \"").statusCode(200);
        happens(id, "\"kind\":\"HEALTH\",\"venue\":\"" + STUDIO + "\",\"health\":\"GOOD\",\"quantity\":3,\"toHealth\":\"WORN\"").statusCode(200);
        happens(id, "\"kind\":\"MOVED\",\"venue\":\"" + STUDIO + "\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200);
        happens(id, "\"kind\":\"REMOVED\",\"venue\":\"" + STUDIO + "\",\"health\":\"WORN\",\"quantity\":1,\"reason\":\"BROKEN\"").statusCode(200);
        happens(id, "\"kind\":\"COUNTED\",\"venue\":\"" + STUDIO + "\",\"health\":\"GOOD\",\"quantity\":6").statusCode(200);
        assertThat(List.of(count(id, STUDIO, "GOOD"), count(id, STUDIO, "WORN"), count(id, null, "GOOD"))).containsExactly(6, 2, 2);

        as(LUISA).when().get("/equipment/{id}/entries", id).then().statusCode(200)
                .body("kind", contains("COUNTED", "REMOVED", "MOVED", "HEALTH", "ADDED"))
                .body("[0].before", equalTo(7), "[1].reason", equalTo("BROKEN"), "[2].toVenue", nullValue(), "[3].toHealth", equalTo("WORN"))
                .body("[4].note", equalTo("New"), "[4].venueName", equalTo("Salle de danse"), "[4].by.name", equalTo("Luisa"),
                        "[4].day", equalTo(LocalDate.now().toString()));
        as(LUISA).queryParam("limit", 2).when().get("/equipment/{id}/entries", id).then().statusCode(200).body("$", hasSize(2));
    }

    @Test
    void there_is_never_less_than_nothing() {
        var id = register("Balls");
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200);
        for (var what : List.of("\"kind\":\"REMOVED\",\"reason\":\"LOST\"", "\"kind\":\"MOVED\",\"toVenue\":\"" + STUDIO + "\"",
                "\"kind\":\"HEALTH\",\"toHealth\":\"WORN\"")) {
            happens(id, what + ",\"health\":\"GOOD\",\"quantity\":3").statusCode(409).body("code", equalTo("NotEnoughEquipment"));
        }
        assertThat(count(id, null, "GOOD")).isEqualTo(2);
        // what is refused leaves no line
        as(LUISA).when().get("/equipment/{id}/entries", id).then().body("$", hasSize(1));
        happens(id, "\"kind\":\"REMOVED\",\"reason\":\"SOLD\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200).body("stock", empty());
    }

    @Test
    void changes_made_at_once_all_count() {
        var id = register("Bands");
        var all = IntStream.range(0, 12).mapToObj(i -> CompletableFuture.runAsync(() ->
                happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1").statusCode(200))).toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(all).join();
        assertThat(count(id, null, "GOOD")).isEqualTo(12);
        as(LUISA).when().get("/equipment/{id}/entries", id).then().body("$", hasSize(12));
    }

    @Test
    void a_use_is_noted_on_its_day_and_changes_no_count() {
        var id = register("Speaker");
        var yesterday = LocalDate.now().minusDays(1);
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1").statusCode(200);
        happens(id, "\"kind\":\"USED\",\"quantity\":1,\"venue\":\"" + STUDIO + "\",\"day\":\"" + yesterday + "\",\"note\":\"Open day\"").statusCode(200);
        assertThat(count(id, null, "GOOD")).isEqualTo(1);
        as(LUISA).when().get("/equipment/{id}/entries", id).then()
                .body("kind", contains("ADDED", "USED"), "[1].day", equalTo(yesterday.toString()), "[1].note", equalTo("Open day"));
        happens(id, "\"kind\":\"USED\",\"quantity\":1,\"day\":\"" + LocalDate.now().plusDays(1) + "\"").statusCode(400);
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1,\"day\":\"" + yesterday + "\"").statusCode(400);
    }

    @Test
    void what_makes_no_sense_is_refused() {
        var id = register("Boxes");
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":5").statusCode(200);
        for (var what : List.of("\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":0", "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":10001",
                "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":9999", "\"kind\":\"ADDED\",\"quantity\":1", "\"health\":\"GOOD\",\"quantity\":1",
                "\"kind\":\"COUNTED\",\"health\":\"GOOD\",\"quantity\":-1", "\"kind\":\"MOVED\",\"health\":\"GOOD\",\"quantity\":1",
                "\"kind\":\"HEALTH\",\"health\":\"GOOD\",\"toHealth\":\"GOOD\",\"quantity\":1", "\"kind\":\"REMOVED\",\"health\":\"GOOD\",\"quantity\":1",
                "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1,\"note\":\"" + "x".repeat(301) + "\"", "\"kind\":\"ADDED\",\"health\":\"GOOD\"")) {
            happens(id, what).statusCode(400);
        }
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1,\"venue\":\"" + UUID.randomUUID() + "\"").statusCode(404);
        happens(UUID.randomUUID().toString(), "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1").statusCode(404);
        as(LUISA).contentType("application/json").body("{\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1}")
                .when().post("/equipment/{id}/entries", id).then().statusCode(400);
        as(LUISA).contentType("application/json").body("{\"name\":\" \"}").when().put("/equipment/{id}", UUID.randomUUID()).then().statusCode(400);
        assertThat(count(id, null, "GOOD")).isEqualTo(5);
    }

    @Test
    void one_with_a_history_is_archived_not_removed() {
        var id = register("Ropes");
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":4").statusCode(200);
        as(LUISA).when().delete("/equipment/{id}", id).then().statusCode(409).body("code", equalTo("EquipmentHasHistory"));
        as(LUISA).contentType("application/json").body("{\"name\":\"Old ropes\",\"archived\":true}")
                .when().put("/equipment/{id}", id).then().statusCode(200).body("archived", equalTo(true), "stock[0].quantity", equalTo(4));
        var mistake = register("Mistake");
        as(LUISA).when().delete("/equipment/{id}", mistake).then().statusCode(204);
        as(LUISA).when().get("/equipment").then().body("id", not(hasItem(mistake))).body("id", hasItem(id));
    }

    @Test
    void what_was_at_a_venue_removed_has_no_fixed_place() {
        var venue = UUID.randomUUID().toString();
        as(LUISA).contentType("application/json").body("{\"name\":\"Salle Est\"}").when().put("/venues/{id}", venue).then().statusCode(201);
        var id = register("Steps");
        happens(id, "\"kind\":\"ADDED\",\"venue\":\"" + venue + "\",\"health\":\"GOOD\",\"quantity\":4").statusCode(200);
        happens(id, "\"kind\":\"ADDED\",\"venue\":\"" + venue + "\",\"health\":\"TO_REPAIR\",\"quantity\":1").statusCode(200);
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200);
        as(LUISA).when().delete("/venues/{id}", venue).then().statusCode(204);
        assertThat(List.of(count(id, venue, "GOOD"), count(id, null, "GOOD"), count(id, null, "TO_REPAIR"))).containsExactly(0, 6, 1);
        as(LUISA).when().get("/equipment/{id}/entries", id).then().body("$", hasSize(5))
                .body("[0].kind", equalTo("MOVED"), "[0].venueName", equalTo("Salle Est"), "[0].by", nullValue());
        as(LUISA).when().delete("/venues/{id}", venue).then().statusCode(404);
    }

    @Test
    void each_business_has_its_own() {
        var id = register("Private");
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1").statusCode(200);
        as(FRANCOIS).when().get("/equipment").then().statusCode(200).body("id", not(hasItem(id)));
        as(FRANCOIS).when().get("/equipment/{id}", id).then().statusCode(404);
        as(FRANCOIS).when().get("/equipment/{id}/entries", id).then().statusCode(404);
        as(FRANCOIS).when().delete("/equipment/{id}", id).then().statusCode(404);
        as(FRANCOIS).contentType("application/json").body("{\"name\":\"Taken\"}").when().put("/equipment/{id}", id).then().statusCode(404);
        as(FRANCOIS).contentType("application/json").body("""
                {"kind":"ADDED","health":"GOOD","quantity":1,"by":{"role":"OWNER","id":"x"}}""")
                .when().post("/equipment/{id}/entries", id).then().statusCode(404);
        // nor another's venue
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1,\"venue\":\"70000000-0000-0000-0000-000000000001\"").statusCode(404);
        assertThat(count(id, null, "GOOD")).isEqualTo(1);
    }

    private static ValidatableResponse put(String path, String body, int status) {
        return as(LUISA).contentType("application/json").body(body).when().put(path).then().statusCode(status);
    }

    private static ValidatableResponse post(String path, String body, int status) {
        return as(LUISA).contentType("application/json").body(body).when().post(path).then().statusCode(status);
    }

    @Test
    void its_pieces_are_numbered_once_labelled() {
        var id = register("Reformers");
        happens(id, "\"kind\":\"ADDED\",\"venue\":\"" + STUDIO + "\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200).body("labelled", equalTo(false), "pieces", empty());
        put("/equipment/" + id, "{\"name\":\"Reformers\",\"labelled\":true}", 200).body("pieces.number", contains(1, 2), "pieces[0].venue", equalTo(STUDIO));
        // left out: as it is
        put("/equipment/" + id, "{\"name\":\"Reformers\"}", 200).body("labelled", equalTo(true));
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200).body("pieces.number", contains(1, 2, 3, 4));
        happens(id, "\"kind\":\"MOVED\",\"health\":\"GOOD\",\"quantity\":1,\"toVenue\":\"" + STUDIO + "\",\"pieces\":[3]").statusCode(200)
                .body("pieces.find { it.number == 3 }.venue", equalTo(STUDIO));
        happens(id, "\"kind\":\"MOVED\",\"health\":\"GOOD\",\"quantity\":1,\"toVenue\":\"" + STUDIO + "\",\"pieces\":[3]").statusCode(409);
        happens(id, "\"kind\":\"COUNTED\",\"health\":\"GOOD\",\"quantity\":1").statusCode(400);
        as(LUISA).queryParam("piece", 3).when().get("/equipment/{id}/entries", id).then().statusCode(200)
                .body("kind", contains("MOVED", "ADDED"), "[0].pieces", contains(3), "[1].pieces", contains(3, 4));
        put("/equipment/" + id, "{\"name\":\"Reformers\",\"labelled\":false}", 200).body("pieces", empty(), "stock.sum { it.quantity }", equalTo(4));
    }

    @Test
    void the_pieces_of_a_venue_removed_have_no_fixed_place() {
        var venue = UUID.randomUUID().toString();
        put("/venues/" + venue, "{\"name\":\"Salle Ouest\"}", 201);
        var id = register("Towers");
        put("/equipment/" + id, "{\"name\":\"Towers\",\"labelled\":true}", 200);
        happens(id, "\"kind\":\"ADDED\",\"venue\":\"" + venue + "\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200);
        as(LUISA).when().delete("/venues/{id}", venue).then().statusCode(204);
        as(LUISA).when().get("/equipment/{id}", id).then().body("pieces.venue", contains(nullValue(), nullValue()), "pieces.number", contains(1, 2));
        as(LUISA).when().get("/equipment/{id}/entries", id).then().body("[0].kind", equalTo("MOVED"), "[0].pieces", contains(1, 2));
    }

    @Test
    void what_it_cost_tells_what_it_is_worth() {
        var id = register("Bikes");
        var bought = LocalDate.now().minusYears(1);
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":2,\"price\":800.5,\"bought\":\"" + bought + "\"").statusCode(200)
                .body("purchases[0].price", equalTo(800.5f), "purchases[0].bought", equalTo(bought.toString()), "unknown", equalTo(0));
        var purchase = happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1").statusCode(200)
                .body("purchases[1].price", nullValue(), "purchases[1].bought", equalTo(LocalDate.now().toString())).extract().<String>path("purchases[1].id");
        put("/equipment/" + id, "{\"name\":\"Bikes\",\"lifeYears\":1}", 200).body("lifeYears", equalTo(1));
        put("/equipment/" + id + "/purchases/" + purchase, "{\"bought\":\"" + LocalDate.now() + "\",\"price\":100}", 200);
        var worth = as(LUISA).when().get("/equipment-value").then().statusCode(200).extract().jsonPath().getMap("find { it.equipment == '" + id + "' }");
        assertThat(worth.get("paid").toString()).isEqualTo("1701.0");
        assertThat(worth.get("value").toString()).isEqualTo("100.0");
        assertThat(worth.get("unpriced")).isEqualTo(0);
        put("/equipment/" + id, "{\"name\":\"Bikes\",\"lifeYears\":0}", 200).body("lifeYears", nullValue());
        // found on a count: told when it was bought later
        happens(id, "\"kind\":\"COUNTED\",\"health\":\"GOOD\",\"quantity\":4").statusCode(200).body("unknown", equalTo(1));
        post("/equipment/" + id + "/purchases", "{\"quantity\":2,\"price\":5}", 409);
        post("/equipment/" + id + "/purchases", "{\"quantity\":1,\"price\":5}", 200).body("unknown", equalTo(0), "purchases", hasSize(3));
        // money, and not of tomorrow
        for (var wrong : List.of("\"price\":-1", "\"price\":1.005", "\"bought\":\"" + LocalDate.now().plusDays(1) + "\"")) {
            happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":1," + wrong).statusCode(400);
        }
        happens(id, "\"kind\":\"REMOVED\",\"health\":\"GOOD\",\"quantity\":1,\"reason\":\"SOLD\",\"price\":3").statusCode(400);
        put("/equipment/" + id + "/purchases/" + UUID.randomUUID(), "{\"bought\":\"" + bought + "\"}", 404);
    }

    @Test
    void its_maintenance_comes_back() {
        var id = register("Rowers");
        var by = "\"by\":{\"role\":\"STAFF\",\"id\":\"acct-1\",\"name\":\"Luisa\"}";
        put("/equipment/" + id, "{\"name\":\"Rowers\",\"maintenanceMonths\":6}", 200).body("maintenanceDue", nullValue());
        post("/equipment/" + id + "/maintenance", "{" + by + "}", 409);
        happens(id, "\"kind\":\"ADDED\",\"health\":\"GOOD\",\"quantity\":2").statusCode(200)
                .body("maintenanceDue", equalTo(LocalDate.now().plusMonths(6).toString()));
        var day = LocalDate.now().minusDays(10);
        post("/equipment/" + id + "/maintenance", "{\"day\":\"" + day + "\",\"note\":\"Oiled\",\"cost\":45.5," + by + "}", 200)
                .body("maintained", equalTo(day.toString()), "maintenanceDue", equalTo(day.plusMonths(6).toString()));
        as(LUISA).when().get("/equipment/{id}/entries", id).then().body("find { it.kind == 'MAINTAINED' }.cost", equalTo(45.5f));
        post("/equipment/" + id + "/maintenance", "{\"day\":\"" + LocalDate.now().plusDays(1) + "\"," + by + "}", 400);
        happens(id, "\"kind\":\"MAINTAINED\",\"quantity\":1").statusCode(400);
        put("/equipment/" + id, "{\"name\":\"Rowers\",\"maintenanceMonths\":0}", 200).body("maintenanceDue", nullValue(), "maintained", equalTo(day.toString()));
    }
}
