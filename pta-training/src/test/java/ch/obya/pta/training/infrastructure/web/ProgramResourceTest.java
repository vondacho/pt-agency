package ch.obya.pta.training.infrastructure.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.training.infrastructure.data.DevSeed;

@QuarkusTest
class ProgramResourceTest {

    private static final String SALSA = "70000000-0000-0000-0000-000000000011";
    private static final String HIPS = "70000000-0000-0000-0000-000000000014";

    private static RequestSpecification as(String tenant) {
        return given().header(TenantContext.HEADER, tenant).contentType(ContentType.JSON);
    }

    @Test
    void a_coach_builds_a_programme_and_assigns_it_and_the_client_follows_it() {
        var client = UUID.randomUUID().toString();
        var draft = Map.of("customer", client, "title", "Dance without pain", "weeks", 4, "author", "lea",
                "sessions", List.of(Map.of("name", "A", "blocks", List.of(
                        Map.of("exercise", SALSA, "sets", 3, "seconds", 120, "restSeconds", 30),
                        Map.of("exercise", HIPS, "sets", 2, "reps", 16)))));
        var id = as(DevSeed.LUISA).body(draft).post("/programs").then().statusCode(201)
                .body("status", equalTo("DRAFT")).body("author", equalTo("lea")).extract().<String>path("id");
        as(DevSeed.LUISA).get("/customers/" + client + "/programs/followed").then().body("size()", equalTo(0));

        var assigned = new java.util.HashMap<String, Object>(draft);
        assigned.put("status", "ASSIGNED");
        assigned.put("author", "someone-else");
        as(DevSeed.LUISA).body(assigned).put("/programs/" + id).then().statusCode(200)
                .body("status", equalTo("ASSIGNED")).body("author", equalTo("lea")).body("customer", equalTo(client));
        as(DevSeed.LUISA).get("/customers/" + client + "/programs/followed").then().statusCode(200)
                .body("program.title", contains("Dance without pain"))
                .body("[0].exercises", hasKey(SALSA))
                .body("[0].exercises.'%s'.name.en".formatted(SALSA), equalTo("Salsa basic step"));
        as(DevSeed.LUISA).queryParam("customer", client).get("/programs").then().body("id", contains(id));
        as(DevSeed.FRANCOIS).get("/programs/" + id).then().statusCode(404);
        as(DevSeed.LUISA).delete("/programs/" + id).then().statusCode(204);
    }

    @Test
    void refuses_exercises_of_another_library() {
        as(DevSeed.LUISA).body(Map.of("title", "X", "sessions", List.of(Map.of("name", "A", "blocks", List.of(
                        Map.of("exercise", DevSeed.GOBLET_SQUAT.toString(), "sets", 3, "reps", 10))))))
                .post("/programs").then().statusCode(400).body("detail", org.hamcrest.Matchers.containsString("Not exercises of the library"));
    }

    @Test
    void copies_a_template_for_a_client() {
        as(DevSeed.LUISA).queryParam("templates", true).get("/programs").then().body("title", hasItem("Dance fit, 4 weeks"));
        var client = UUID.randomUUID().toString();
        as(DevSeed.LUISA).body(Map.of("customer", client, "author", "lea")).post("/programs/" + DevSeed.DANCE_FIT + "/copy")
                .then().statusCode(201).body("customer", equalTo(client)).body("status", equalTo("DRAFT"))
                .body("title", equalTo("Dance fit, 4 weeks")).body("sessions[0].blocks.size()", equalTo(3));
        as(DevSeed.LUISA).queryParam("templates", true).get("/programs").then().body("customer", not(hasItem(client)));
    }

    @Test
    void alice_follows_her_seeded_programme() {
        as(DevSeed.FRANCOIS).get("/customers/" + DevSeed.ALICE + "/programs/followed").then().statusCode(200)
                .body("program.title", contains("Strong back, 6 weeks"))
                .body("[0].program.sessions.name", contains("A — legs and core", "B — upper body"));
    }

    @Test
    void refuses_assigning_a_template() {
        as(DevSeed.LUISA).body(Map.of("title", "Dance fit, 4 weeks", "status", "ASSIGNED", "sessions", List.of(Map.of("name", "A",
                "blocks", List.of(Map.of("exercise", SALSA, "sets", 1, "reps", 8)))))).put("/programs/" + DevSeed.DANCE_FIT)
                .then().statusCode(400);
    }

    @Test
    void a_template_bought_becomes_the_customer_s_own_programme_once_per_order() {
        var client = UUID.randomUUID().toString();
        var order = UUID.randomUUID().toString();
        var sold = Map.of("customer", client, "order", order);
        String id = as(DevSeed.LUISA).body(sold).post("/programs/" + DevSeed.DANCE_FIT + "/sold").then().statusCode(200)
                .body("customer", equalTo(client), "status", equalTo("ASSIGNED"), "title", equalTo("Dance fit, 4 weeks"))
                .extract().path("id");
        // the same order again (a retried activation): the same copy
        as(DevSeed.LUISA).body(sold).post("/programs/" + DevSeed.DANCE_FIT + "/sold").then().statusCode(200).body("id", equalTo(id));
        as(DevSeed.LUISA).get("/customers/" + client + "/programs/followed").then().statusCode(200).body("program.id", contains(id));
        // only a template is sold, in its business
        as(DevSeed.LUISA).body(Map.of("customer", client, "order", UUID.randomUUID().toString())).post("/programs/" + id + "/sold").then().statusCode(404);
        as(DevSeed.FRANCOIS).body(Map.of("customer", client, "order", UUID.randomUUID().toString())).post("/programs/" + DevSeed.DANCE_FIT + "/sold").then().statusCode(404);
    }
}
