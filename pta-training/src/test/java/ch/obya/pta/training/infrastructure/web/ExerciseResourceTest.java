package ch.obya.pta.training.infrastructure.web;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.training.infrastructure.data.DevSeed;

@QuarkusTest
class ExerciseResourceTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13};

    private static RequestSpecification as(String tenant) {
        return given().header(TenantContext.HEADER, tenant);
    }

    @Test
    void lists_the_business_library_only() {
        as(DevSeed.FRANCOIS).get("/exercises").then().statusCode(200)
                .body("name.en", hasItem("Goblet squat"))
                .body("name.en", not(hasItem("Salsa basic step")));
        as(DevSeed.LUISA).get("/exercises/" + DevSeed.GOBLET_SQUAT).then().statusCode(404);
    }

    @Test
    void filters_by_words_level_equipment_muscle_goal_and_visibility() {
        as(DevSeed.FRANCOIS).queryParam("q", "SQUAT").get("/exercises").then().body("name.en", containsInAnyOrder("Goblet squat"));
        as(DevSeed.FRANCOIS).queryParam("level", "BEGINNER").get("/exercises").then().body("level", everyItem(is("BEGINNER")));
        // a client with a mat and nothing else: body weight and mat exercises only
        as(DevSeed.FRANCOIS).queryParam("equipment", "NONE").queryParam("equipment", "MAT").get("/exercises").then()
                .body("name.en", containsInAnyOrder("Push-up", "Plank"));
        as(DevSeed.LUISA).queryParam("muscle", "BACK").get("/exercises").then().body("name.en", containsInAnyOrder("Resistance band row"));
        as(DevSeed.LUISA).queryParam("goal", "MOBILITY").get("/exercises").then().body("name.en", containsInAnyOrder("Hip circles"));
        as(DevSeed.FRANCOIS).queryParam("visibility", "FOR_SALE").get("/exercises").then()
                .body("name.en", containsInAnyOrder("Romanian deadlift", "Farmer's carry"));
    }

    @Test
    void writes_changes_and_removes_an_exercise_with_its_pictures() {
        var id = as(DevSeed.LUISA).contentType(ContentType.JSON)
                .body(Map.of("name", Map.of("fr", "Merengue", "en", "Merengue step"), "level", "BEGINNER",
                        "muscles", new String[]{"FULL_BODY"}, "goals", new String[]{"CARDIO"}, "author", "luisa",
                        "videoUrl", "https://youtu.be/MeIiIdhvXT4"))
                .post("/exercises").then().statusCode(201).body("author", equalTo("luisa"))
                .body("equipment", containsInAnyOrder("NONE")).extract().<String>path("id");

        var picture = as(DevSeed.LUISA).contentType("image/png").body(PNG).post("/exercises/" + id + "/pictures")
                .then().statusCode(201).body("contentType", equalTo("image/png")).extract().<String>path("name");
        // as the portals ask
        as(DevSeed.LUISA).header("Accept", "application/json, application/problem+json;q=0.9").get("/exercises/" + id + "/pictures/" + picture)
                .then().statusCode(200).contentType("image/png");
        as(DevSeed.LUISA).get("/exercises/" + id + "/pictures/" + picture).then().statusCode(200)
                .contentType("image/png").header("Cache-Control", "public, max-age=86400");
        as(DevSeed.FRANCOIS).get("/exercises/" + id + "/pictures/" + picture).then().statusCode(404);

        as(DevSeed.LUISA).contentType(ContentType.JSON)
                .body(Map.of("name", Map.of("en", "Merengue"), "level", "INTERMEDIATE", "visibility", "SHARED", "author", "lea"))
                .put("/exercises/" + id).then().statusCode(200)
                .body("level", equalTo("INTERMEDIATE")).body("author", equalTo("luisa")).body("pictures.name", hasItem(picture));

        as(DevSeed.LUISA).delete("/exercises/" + id + "/pictures/" + picture).then().statusCode(204);
        as(DevSeed.LUISA).delete("/exercises/" + id).then().statusCode(204);
        as(DevSeed.LUISA).get("/exercises/" + id).then().statusCode(404);
    }

    @Test
    void refuses_bad_videos_pictures_and_languages() {
        as(DevSeed.LUISA).contentType(ContentType.JSON)
                .body(Map.of("name", Map.of("en", "X"), "videoUrl", "https://example.com/v.mp4"))
                .post("/exercises").then().statusCode(400).contentType("application/problem+json");
        as(DevSeed.LUISA).contentType(ContentType.JSON).body(Map.of("name", Map.of("it", "X")))
                .post("/exercises").then().statusCode(400);
        as(DevSeed.FRANCOIS).contentType("image/jpeg").body(PNG).post("/exercises/" + DevSeed.GOBLET_SQUAT + "/pictures")
                .then().statusCode(400);
        as(DevSeed.FRANCOIS).contentType("image/gif").body(PNG).post("/exercises/" + DevSeed.GOBLET_SQUAT + "/pictures")
                .then().statusCode(415);
    }

    @Test
    void needs_a_business() {
        given().get("/exercises").then().statusCode(400);
    }

    @Test
    void names_its_vocabulary() {
        given().get("/platform/vocabulary").then().statusCode(200)
                .body("levels", containsInAnyOrder("BEGINNER", "INTERMEDIATE", "ADVANCED"))
                .body("contraindications", hasItem("KNEE"));
    }
}
