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

/** Lucia Núñez's coaches in the marketplace, where Fabien Gérard shares his goblet squat and push-up. */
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
        as(DevSeed.LUCIA).get("/marketplace").then().statusCode(200)
                .body("name.en", containsInAnyOrder("Goblet squat", "Push-up"))
                .body("owner", containsInAnyOrder(DevSeed.FABIEN, DevSeed.FABIEN));
        as(DevSeed.LUCIA).queryParam("q", "push").get("/marketplace").then().body("id", equalTo(List.of(PUSH_UP)));
        // a business's own shared exercises are not offered to it
        as(DevSeed.FABIEN).get("/marketplace").then().body("name.en", equalTo(List.of("Salsa basic step")));
        // what is for sale or private is not shared
        as(DevSeed.LUCIA).post("/marketplace/" + DEADLIFT + "/use").then().statusCode(404);
        as(DevSeed.LUCIA).post("/marketplace/70000000-0000-0000-0000-000000000011/use").then().statusCode(404);
    }

    @Test
    void uses_one_as_it_is_read_only_in_programmes_and_stops_using_it() {
        as(DevSeed.LUCIA).post("/marketplace/" + PUSH_UP + "/use").then().statusCode(200)
                .body("owner", equalTo(DevSeed.FABIEN)).body("name.en", equalTo("Push-up"));
        as(DevSeed.LUCIA).get("/exercises").then().body("find { it.id == '%s' }.owner".formatted(PUSH_UP), equalTo(DevSeed.FABIEN));
        as(DevSeed.LUCIA).get("/exercises/" + PUSH_UP).then().statusCode(200).body("owner", equalTo(DevSeed.FABIEN));
        as(DevSeed.LUCIA).get("/marketplace").then().body("find { it.id == '%s' }.used".formatted(PUSH_UP), equalTo(true));
        // not hers to change
        as(DevSeed.LUCIA).body(Map.of("name", Map.of("en", "Mine"), "level", "BEGINNER")).put("/exercises/" + PUSH_UP)
                .then().statusCode(400).body("detail", containsString("copy it"));
        // in her programmes
        var program = as(DevSeed.LUCIA).body(Map.of("title", "With push-ups", "sessions", List.of(Map.of("name", "A",
                        "blocks", List.of(Map.of("exercise", PUSH_UP, "sets", 3, "reps", 8))))))
                .post("/programs").then().statusCode(201).extract().<String>path("id");
        as(DevSeed.LUCIA).get("/programs/" + program).then().body("exercises.'%s'.name.en".formatted(PUSH_UP), equalTo("Push-up"));

        as(DevSeed.LUCIA).delete("/exercises/" + PUSH_UP).then().statusCode(204);
        as(DevSeed.LUCIA).get("/exercises").then().body("id", not(hasItem(PUSH_UP)));
        as(DevSeed.FABIEN).get("/exercises/" + PUSH_UP).then().statusCode(200).body("owner", nullValue());
        as(DevSeed.LUCIA).delete("/programs/" + program).then().statusCode(204);
    }

    @Test
    void copies_one_as_her_own_with_credit() {
        var copy = as(DevSeed.LUCIA).body(Map.of("author", "lea")).post("/marketplace/" + SQUAT + "/copy").then().statusCode(201)
                .body("visibility", equalTo("PRIVATE")).body("author", equalTo("lea")).body("owner", nullValue())
                .body("copiedFrom", equalTo(DevSeed.FABIEN)).body("name.fr", equalTo("Squat goblet"))
                .extract().<String>path("id");
        as(DevSeed.LUCIA).get("/exercises/" + copy).then().body("copiedFrom", equalTo(DevSeed.FABIEN));
        as(DevSeed.LUCIA).get("/marketplace").then().body("find { it.id == '%s' }.copied".formatted(SQUAT), equalTo(true));
        // hers to change
        as(DevSeed.LUCIA).body(Map.of("name", Map.of("en", "Goblet squat, slow"), "level", "BEGINNER", "equipment", List.of("DUMBBELLS")))
                .put("/exercises/" + copy).then().statusCode(200);
        as(DevSeed.FABIEN).get("/exercises/" + SQUAT).then().body("name.en", equalTo("Goblet squat"));
        as(DevSeed.LUCIA).delete("/exercises/" + copy).then().statusCode(204);
        as(DevSeed.LUCIA).get("/marketplace").then().body("find { it.id == '%s' }.copied".formatted(SQUAT), equalTo(false));
    }
}
