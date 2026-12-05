package ch.obya.pta.training.infrastructure.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.training.infrastructure.data.DevSeed;

@QuarkusTest
class AnamnesisResourceTest {

    private static RequestSpecification as(String tenant) {
        return given().header(TenantContext.HEADER, tenant).contentType(ContentType.JSON);
    }

    @Test
    void a_client_submits_with_consent_and_a_coach_reviews() {
        var client = UUID.randomUUID();
        var answers = Map.of("goals", new String[]{"STRENGTH"}, "level", "INTERMEDIATE", "sessionsPerWeek", 3,
                "equipment", new String[]{"DUMBBELLS"}, "conditions", new String[]{"LOWER_BACK"},
                "screening", Map.of("CHEST_PAIN", false));
        as(DevSeed.FRANCOIS).body(answers).put("/customers/" + client + "/anamnesis").then().statusCode(400)
                .body("detail", equalTo("The consent to the processing of health data is required."));

        var first = new java.util.HashMap<String, Object>(answers);
        first.put("consent", true);
        as(DevSeed.FRANCOIS).body(first).put("/customers/" + client + "/anamnesis").then().statusCode(200)
                .body("version", equalTo(1)).body("reviewed", equalTo(false)).body("doctorFirst", equalTo(false))
                .body("equipment", containsInAnyOrder("DUMBBELLS", "NONE")).body("consent.text", equalTo("health-data-2026-12"));
        as(DevSeed.FRANCOIS).get("/anamneses/to-review").then().body("customer", hasItem(client.toString()));

        // changed later: the consent given stays
        as(DevSeed.FRANCOIS).body(Map.of("level", "INTERMEDIATE", "conditions", new String[]{"LOWER_BACK", "KNEE"},
                "goals", new String[]{"STRENGTH"}, "sessionsPerWeek", 3, "screening", Map.of("DIZZINESS", true))).put("/customers/" + client + "/anamnesis").then().statusCode(200)
                .body("version", equalTo(2)).body("doctorFirst", equalTo(true));

        var review = Map.of("level", "BEGINNER", "conditions", new String[]{"KNEE"}, "coach", "marco",
                "reviewNotes", "Start light, see how the knee responds.", "screening", Map.of());
        as(DevSeed.FRANCOIS).body(review).post("/customers/" + client + "/anamnesis/review").then().statusCode(200)
                .body("version", equalTo(3)).body("level", equalTo("BEGINNER")).body("review.coach", equalTo("marco"))
                .body("sessionsPerWeek", equalTo(3)) // not mentioned: kept
                .body("goals", contains("STRENGTH"))
                .body("doctorFirst", equalTo(true)); // the client's screening stays theirs
        as(DevSeed.FRANCOIS).get("/anamneses/to-review").then().body("customer", not(hasItem(client.toString())));
        as(DevSeed.FRANCOIS).get("/customers/" + client + "/anamnesis/history").then().body("version", contains(3, 2, 1));

        as(DevSeed.LUISA).get("/customers/" + client + "/anamnesis").then().statusCode(404);

        as(DevSeed.FRANCOIS).delete("/customers/" + client + "/anamnesis").then().statusCode(204);
        as(DevSeed.FRANCOIS).get("/customers/" + client + "/anamnesis").then().statusCode(404);
        as(DevSeed.FRANCOIS).get("/customers/" + client + "/anamnesis/history").then().body("size()", equalTo(0));
    }

    @Test
    void camille_is_to_review_and_the_library_is_flagged_for_her_knee() {
        as(DevSeed.LUISA).get("/anamneses/to-review").then().statusCode(200)
                .body("find { it.customer == '%s' }.doctorFirst".formatted(DevSeed.CAMILLE), equalTo(true))
                .body("find { it.customer == '%s' }.review".formatted(DevSeed.CAMILLE), nullValue());
        as(DevSeed.LUISA).get("/customers/" + DevSeed.CAMILLE + "/exercises").then().statusCode(200)
                .body("find { it.exercise.name.en == 'Reggaeton squat jump' }.flags", contains("KNEE"))
                .body("find { it.exercise.name.en == 'Reggaeton squat jump' }.suitable", equalTo(false))
                .body("find { it.exercise.name.en == 'Resistance band row' }.suitable", equalTo(true))
                .body("[0].suitable", equalTo(true))
                .body("find { it.exercise.name.en == 'Hip circles' }", notNullValue());
    }

    @Test
    void refuses_a_review_without_its_coach() {
        as(DevSeed.LUISA).body(Map.of("level", "BEGINNER")).post("/customers/" + DevSeed.CAMILLE + "/anamnesis/review")
                .then().statusCode(400);
    }
}
