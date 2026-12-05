package ch.obya.pta.training.infrastructure.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.training.infrastructure.data.DevSeed;

/** Luisa Castañeda's coaches in the marketplace, where François Marques shares his goblet squat and push-up. */
@QuarkusTest
class MarketplaceResourceTest {

    private static final String SQUAT = DevSeed.GOBLET_SQUAT.toString();
    private static final String PUSH_UP = "70000000-0000-0000-0000-000000000003";
    private static final String DEADLIFT = "70000000-0000-0000-0000-000000000002";

    private static RequestSpecification as(String tenant) {
        return given().header(TenantContext.HEADER, tenant).contentType(ContentType.JSON);
    }

    @Test
    void offers_what_other_businesses_share_only() {
        as(DevSeed.LUISA).get("/marketplace").then().statusCode(200)
                .body("name.en", containsInAnyOrder("Goblet squat", "Push-up"))
                .body("owner", containsInAnyOrder(DevSeed.FRANCOIS, DevSeed.FRANCOIS));
        as(DevSeed.LUISA).queryParam("q", "push").get("/marketplace").then().body("id", equalTo(List.of(PUSH_UP)));
        // a business's own shared exercises are not offered to it
        as(DevSeed.FRANCOIS).get("/marketplace").then().body("name.en", equalTo(List.of("Salsa basic step")));
        // what is for sale or private is not shared
        as(DevSeed.LUISA).post("/marketplace/" + DEADLIFT + "/use").then().statusCode(404);
        as(DevSeed.LUISA).post("/marketplace/70000000-0000-0000-0000-000000000011/use").then().statusCode(404);
    }

    @Test
    void uses_one_as_it_is_read_only_in_programmes_and_stops_using_it() {
        as(DevSeed.LUISA).post("/marketplace/" + PUSH_UP + "/use").then().statusCode(200)
                .body("owner", equalTo(DevSeed.FRANCOIS)).body("name.en", equalTo("Push-up"));
        as(DevSeed.LUISA).get("/exercises").then().body("find { it.id == '%s' }.owner".formatted(PUSH_UP), equalTo(DevSeed.FRANCOIS));
        as(DevSeed.LUISA).get("/exercises/" + PUSH_UP).then().statusCode(200).body("owner", equalTo(DevSeed.FRANCOIS));
        as(DevSeed.LUISA).get("/marketplace").then().body("find { it.id == '%s' }.used".formatted(PUSH_UP), equalTo(true));
        // not hers to change
        as(DevSeed.LUISA).body(Map.of("name", Map.of("en", "Mine"), "level", "BEGINNER")).put("/exercises/" + PUSH_UP)
                .then().statusCode(400).body("detail", containsString("copy it"));
        // in her programmes
        var program = as(DevSeed.LUISA).body(Map.of("title", "With push-ups", "sessions", List.of(Map.of("name", "A",
                        "blocks", List.of(Map.of("exercise", PUSH_UP, "sets", 3, "reps", 8))))))
                .post("/programs").then().statusCode(201).extract().<String>path("id");
        as(DevSeed.LUISA).get("/programs/" + program).then().body("exercises.'%s'.name.en".formatted(PUSH_UP), equalTo("Push-up"));

        as(DevSeed.LUISA).delete("/exercises/" + PUSH_UP).then().statusCode(204);
        as(DevSeed.LUISA).get("/exercises").then().body("id", not(hasItem(PUSH_UP)));
        as(DevSeed.FRANCOIS).get("/exercises/" + PUSH_UP).then().statusCode(200).body("owner", nullValue());
        as(DevSeed.LUISA).delete("/programs/" + program).then().statusCode(204);
    }

    @Test
    void copies_one_as_her_own_with_credit() {
        var copy = as(DevSeed.LUISA).body(Map.of("author", "lea")).post("/marketplace/" + SQUAT + "/copy").then().statusCode(201)
                .body("visibility", equalTo("PRIVATE")).body("author", equalTo("lea")).body("owner", nullValue())
                .body("copiedFrom", equalTo(DevSeed.FRANCOIS)).body("name.fr", equalTo("Squat goblet"))
                .extract().<String>path("id");
        as(DevSeed.LUISA).get("/exercises/" + copy).then().body("copiedFrom", equalTo(DevSeed.FRANCOIS));
        as(DevSeed.LUISA).get("/marketplace").then().body("find { it.id == '%s' }.copied".formatted(SQUAT), equalTo(true));
        // hers to change
        as(DevSeed.LUISA).body(Map.of("name", Map.of("en", "Goblet squat, slow"), "level", "BEGINNER", "equipment", List.of("DUMBBELLS")))
                .put("/exercises/" + copy).then().statusCode(200);
        as(DevSeed.FRANCOIS).get("/exercises/" + SQUAT).then().body("name.en", equalTo("Goblet squat"));
        as(DevSeed.LUISA).delete("/exercises/" + copy).then().statusCode(204);
        as(DevSeed.LUISA).get("/marketplace").then().body("find { it.id == '%s' }.copied".formatted(SQUAT), equalTo(false));
    }
}
