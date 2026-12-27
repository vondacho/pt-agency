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
}
