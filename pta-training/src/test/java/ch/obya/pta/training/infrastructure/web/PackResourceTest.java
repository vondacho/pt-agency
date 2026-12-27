package ch.obya.pta.training.infrastructure.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.training.infrastructure.data.DevSeed;

/** François sells "Strength basics" (his deadlift and another exercise for sale); Luisa sells "Latin cardio". */
@QuarkusTest
class PackResourceTest {

    private static final String DEADLIFT = "70000000-0000-0000-0000-000000000002";
    private static final String PUSH_UP = "70000000-0000-0000-0000-000000000003";
    private static final String JUMP = "70000000-0000-0000-0000-000000000013";

    private static RequestSpecification as(String tenant) {
        return given().header(TenantContext.HEADER, tenant).contentType(ContentType.JSON);
    }

    @Test
    void a_seller_writes_a_pack_of_its_exercises_for_sale_only() {
        var draft = Map.of("title", Map.of("en", "Deadlifts"), "exercises", List.of(DEADLIFT), "price", 12.5, "currency", "EUR");
        var id = as(DevSeed.FRANCOIS).body(draft).post("/packs").then().statusCode(201)
                .body("status", equalTo("DRAFT")).body("price", equalTo(12.5f)).extract().<String>path("id");
        as(DevSeed.FRANCOIS).body(Map.of("title", Map.of("en", "X"), "exercises", List.of(PUSH_UP))).post("/packs")
                .then().statusCode(400).body("detail", containsString("for sale only"));
        as(DevSeed.LUISA).body(Map.of("title", Map.of("en", "X"), "exercises", List.of(DEADLIFT))).post("/packs").then().statusCode(400);

        var published = new java.util.HashMap<String, Object>(draft);
        published.put("status", "PUBLISHED");
        as(DevSeed.FRANCOIS).body(published).put("/packs/" + id).then().statusCode(200).body("status", equalTo("PUBLISHED"));
        as(DevSeed.LUISA).get("/marketplace/packs").then().body("title.en", hasItem("Deadlifts"));
        as(DevSeed.FRANCOIS).get("/marketplace/packs").then().body("title.en", not(hasItem("Deadlifts")));
        as(DevSeed.FRANCOIS).delete("/packs/" + id).then().statusCode(204);
        as(DevSeed.LUISA).get("/marketplace/packs").then().body("title.en", not(hasItem("Deadlifts")));
    }

    @Test
    void a_buyer_sees_what_a_pack_holds_but_not_its_steps_then_holds_it_once_paid() {
        var buyer = "buyer-" + UUID.randomUUID().toString().substring(0, 8);
        as(buyer).get("/marketplace/packs").then().statusCode(200)
                .body("find { it.id == '%s' }.seller".formatted(DevSeed.STRENGTH_PACK), equalTo(DevSeed.FRANCOIS))
                .body("find { it.id == '%s' }.items.name.en".formatted(DevSeed.STRENGTH_PACK), hasItem("Romanian deadlift"))
                .body("find { it.id == '%s' }.items[0].instructions".formatted(DevSeed.STRENGTH_PACK), nullValue())
                .body("find { it.id == '%s' }.held".formatted(DevSeed.STRENGTH_PACK), equalTo(false));
        as(buyer).get("/exercises/" + DEADLIFT).then().statusCode(404);

        var order = UUID.randomUUID().toString();
        as(buyer).body(Map.of("pack", DevSeed.STRENGTH_PACK.toString(), "order", order)).post("/licences").then().statusCode(200)
                .body("seller", equalTo(DevSeed.FRANCOIS)).body("exercises", hasItem(DEADLIFT));
        // once: a second notification grants nothing more
        as(buyer).body(Map.of("pack", DevSeed.STRENGTH_PACK.toString(), "order", UUID.randomUUID().toString())).post("/licences")
                .then().statusCode(200).body("order", equalTo(order));
        as(buyer).get("/licences").then().body("pack", contains(DevSeed.STRENGTH_PACK.toString()));
        as(buyer).get("/marketplace/packs").then().body("find { it.id == '%s' }.held".formatted(DevSeed.STRENGTH_PACK), equalTo(true));

        // in its library, the seller's, read only, for good
        as(buyer).get("/exercises/" + DEADLIFT).then().statusCode(200).body("owner", equalTo(DevSeed.FRANCOIS)).body("licensed", equalTo(true))
                .body("instructions.en", containsString("hips back"));
        as(buyer).body(Map.of("name", Map.of("en", "Mine"), "level", "BEGINNER")).put("/exercises/" + DEADLIFT).then().statusCode(400);
        as(buyer).delete("/exercises/" + DEADLIFT).then().statusCode(400).body("detail", containsString("stays"));
        as(DevSeed.FRANCOIS).get("/packs/sales").then().body("buyer", hasItem(buyer));
        // sold: withdrawn, not removed
        as(DevSeed.FRANCOIS).delete("/packs/" + DevSeed.STRENGTH_PACK).then().statusCode(400).body("detail", containsString("withdraw"));
    }

    @Test
    void a_customer_who_bought_a_pack_opens_its_exercises_as_they_were_sold() {
        var customer = UUID.randomUUID().toString();
        var order = UUID.randomUUID().toString();
        // a draft: not offered to other businesses, sold in the business's own shop
        var draft = Map.of("title", Map.of("en", "At home"), "exercises", List.of(DEADLIFT), "price", 12.5, "currency", "EUR");
        var id = as(DevSeed.FRANCOIS).body(draft).post("/packs").then().statusCode(201).extract().<String>path("id");
        as(DevSeed.FRANCOIS).get("/customers/" + customer + "/packs").then().statusCode(200).body("size()", equalTo(0));

        as(DevSeed.FRANCOIS).body(Map.of("customer", customer, "order", order)).post("/packs/" + id + "/sold").then().statusCode(200);
        // once: a second notification changes nothing; another business's pack is not theirs to open
        as(DevSeed.FRANCOIS).body(Map.of("customer", customer, "order", UUID.randomUUID().toString())).post("/packs/" + id + "/sold")
                .then().statusCode(200).body("order", equalTo(order));
        as(DevSeed.LUISA).body(Map.of("customer", customer, "order", order)).post("/packs/" + id + "/sold").then().statusCode(404);
        as(DevSeed.LUISA).get("/customers/" + customer + "/packs").then().statusCode(200).body("size()", equalTo(0));

        // the pack emptied since: what was sold stays theirs
        as(DevSeed.FRANCOIS).body(Map.of("title", Map.of("en", "Renamed"), "exercises", List.of())).put("/packs/" + id).then().statusCode(200);
        as(DevSeed.FRANCOIS).get("/customers/" + customer + "/packs").then().statusCode(200).body("pack", contains(id))
                .body("[0].title.en", equalTo("At home")).body("[0].exercises.id", contains(DEADLIFT))
                .body("[0].exercises[0].instructions.en", containsString("hips back"));
        as(DevSeed.FRANCOIS).delete("/packs/" + id).then().statusCode(400).body("detail", containsString("withdraw"));
        as(DevSeed.FRANCOIS).body(Map.of("customer", UUID.randomUUID().toString(), "order", order)).post("/packs/" + id + "/sold").then().statusCode(400);
    }

    @Test
    void a_business_does_not_buy_its_own_pack_and_invoicing_reads_any() {
        as(DevSeed.LUISA).body(Map.of("pack", DevSeed.LATIN_PACK.toString(), "order", UUID.randomUUID().toString())).post("/licences")
                .then().statusCode(400);
        given().get("/platform/packs/" + DevSeed.LATIN_PACK).then().statusCode(200)
                .body("seller", equalTo(DevSeed.LUISA)).body("price", equalTo(19.0f)).body("currency", equalTo("CHF"))
                .body("exercises", containsInAnyOrder(JUMP));
    }
}
