package ch.obya.pta.acceptance;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.specification.RequestSpecification;

import static ch.obya.pta.acceptance.World.exercise;
import static ch.obya.pta.acceptance.World.programme;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

/**
 * pta-training as it is deployed: the library and its pictures, the health answers, the programmes and the packs sold.
 */
@QuarkusIntegrationTest
@TestProfile(AsDeployed.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TrainingIT {

    DevServicesContext services;

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    private static final String CAMILLE = UUID.randomUUID().toString();
    private static final String LUCIA = "lucia-nunez";
    private static final String FABIEN = "fabien-gerard";

    private static RequestSpecification coach(String business) {
        return AsDeployed.calledBy("pta-coaches-portal", business).contentType("application/json");
    }

    private static RequestSpecification client() {
        return AsDeployed.calledBy("pta-customers-portal", LUCIA).contentType("application/json");
    }

    private static RequestSpecification payments(String business) {
        return AsDeployed.calledBy("pta-invoicing", business).contentType("application/json");
    }

    private static String write(String business, String name, String visibility) {
        return coach(business).body(exercise(name, visibility, Map.of("equipment", List.of("MAT"), "contraindications", List.of("KNEE"))))
                .post("/exercises").then().statusCode(201).extract().path("id");
    }

    @Test
    @Order(1)
    void an_exercise_is_written_with_its_picture_and_shared() {
        var plank = write(FABIEN, "Plank", "SHARED");
        var picture = coach(FABIEN).contentType("image/png").body(PNG).post("/exercises/{id}/pictures", plank)
                .then().statusCode(201).extract().<String>path("name");
        assertThat(coach(FABIEN).get("/exercises/{id}/pictures/{name}", plank, picture).then().statusCode(200).contentType("image/png")
                .extract().asByteArray()).isEqualTo(PNG);

        coach(LUCIA).get("/marketplace").then().statusCode(200).body("id", hasItem(plank));
        coach(LUCIA).post("/marketplace/{id}/use", plank).then().statusCode(200);
        coach(LUCIA).queryParam("equipment", "MAT").get("/exercises").then().statusCode(200).body("id", contains(plank));
    }

    @Test
    @Order(2)
    void a_client_sends_health_answers_and_the_coach_reviews_them() {
        client().body(Map.of("consent", true, "level", "BEGINNER", "goals", List.of("CARDIO"), "conditions", List.of("KNEE"),
                "screening", Map.of("CHEST_PAIN", true))).put("/customers/{id}/anamnesis", CAMILLE).then().statusCode(200);
        coach(LUCIA).get("/anamneses/to-review").then().statusCode(200).body("customer", contains(CAMILLE));

        var sent = coach(LUCIA).get("/customers/{id}/anamnesis", CAMILLE).then().statusCode(200).body("doctorFirst", equalTo(true)).extract().jsonPath();
        coach(LUCIA).body(Map.of("coach", "lea", "level", "BEGINNER", "conditions", List.of("KNEE"), "goals", List.of("BALANCE"),
                "read", Map.of("version", sent.getInt("version"), "submittedAt", sent.getString("submittedAt"))))
                .post("/customers/{id}/anamnesis/review", CAMILLE).then().statusCode(200);
        coach(LUCIA).get("/customers/{id}/exercises", CAMILLE).then().statusCode(200).body("[0].flags", contains("KNEE"));
    }

    @Test
    @Order(3)
    void a_client_follows_a_programme() {
        var salsa = write(LUCIA, "Salsa", "PRIVATE");
        var id = coach(LUCIA).body(programme(CAMILLE, "ASSIGNED", salsa)).post("/programs").then().statusCode(201).extract().<String>path("id");
        client().get("/customers/{id}/programs/followed", CAMILLE).then().statusCode(200).body("program.id", contains(id));
    }

    @Test
    @Order(4)
    void a_pack_is_bought_by_a_business_and_by_a_client() {
        var squat = write(FABIEN, "Squat", "FOR_SALE");
        var pack = coach(FABIEN).body(Map.of("title", Map.of("en", "Strength"), "exercises", List.of(squat), "currency", "CHF",
                "status", "PUBLISHED", "price", 29)).post("/packs").then().statusCode(201).extract().<String>path("id");

        payments(LUCIA).body(Map.of("pack", pack, "order", UUID.randomUUID())).post("/licences").then().statusCode(200);
        coach(LUCIA).get("/exercises").then().statusCode(200).body("id", hasItem(squat));
        coach(FABIEN).get("/packs/sales").then().statusCode(200).body("buyer", contains(LUCIA));

        payments(FABIEN).body(Map.of("customer", CAMILLE, "order", UUID.randomUUID())).post("/packs/{id}/sold", pack).then().statusCode(200);
        AsDeployed.calledBy("pta-customers-portal", FABIEN).get("/customers/{id}/packs", CAMILLE).then().statusCode(200)
                .body("[0].exercises.id", contains(squat));
    }

    @Test
    @Order(5)
    void a_client_closes_their_account() {
        AsDeployed.calledBy("pta-customer", LUCIA).contentType("application/json").body(Map.of("before", Instant.now().toString()))
                .post("/customers/{id}/closure", CAMILLE).then().statusCode(204);
        client().get("/customers/{id}/anamnesis", CAMILLE).then().statusCode(404);
    }

    /** Last: what the others wrote. */
    @Test
    @Order(Integer.MAX_VALUE)
    void every_kind_of_thing_kept_was_written() {
        AsDeployed.everyTableWasWritten(services);
    }
}
