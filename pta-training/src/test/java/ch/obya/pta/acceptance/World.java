package ch.obya.pta.acceptance;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.cucumber.java.en.Then;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.tenant.TenantContext;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Who takes part in one scenario, in businesses of its own, and the last answer. */
@ScenarioScope
public class World {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    private final String scenario = UUID.randomUUID().toString().substring(0, 8);

    private final String camille = UUID.randomUUID().toString();
    private Response answer;

    /** Lucia's business, where Lea coaches. */
    String lucia() {
        return "lucia-" + scenario;
    }

    String fabien() {
        return "fabien-" + scenario;
    }

    /** Lucia's client. */
    String camille() {
        return camille;
    }

    Response answer() {
        return answer;
    }

    void answered(Response answer) {
        this.answer = answer;
    }

    static RequestSpecification as(String business) {
        return given().header(TenantContext.HEADER, business).contentType("application/json");
    }

    static JsonPath read(String business, String path, Object... parameters) {
        return as(business).get(path, parameters).then().statusCode(200).extract().jsonPath();
    }

    /** An exercise as a coach writes it: {@code more} adds to it, or replaces. */
    static Map<String, Object> exercise(String name, String visibility, Map<String, Object> more) {
        var exercise = new HashMap<String, Object>(Map.of("name", Map.of("en", name), "level", "BEGINNER", "visibility", visibility));
        exercise.putAll(more);
        return exercise;
    }

    static String write(String business, Map<String, Object> exercise) {
        return as(business).body(exercise).post("/exercises").then().statusCode(201).extract().path("id");
    }

    static String write(String business, String name, String visibility) {
        return write(business, exercise(name, visibility, Map.of()));
    }

    static Response rewrite(String business, String id, String name, String visibility) {
        return as(business).body(exercise(name, visibility, Map.of())).put("/exercises/{id}", id);
    }

    static Response addPicture(String business, String exercise) {
        return as(business).contentType("image/png").body(PNG).post("/exercises/{id}/pictures", exercise);
    }

    static List<String> library(String business) {
        return read(business, "/exercises").getList("id");
    }

    static Map<String, Object> programme(String customer, String status, String... exercises) {
        var programme = new HashMap<String, Object>(Map.of("title", "Dance fit", "weeks", 4, "status", status, "author", "lea",
                "sessions", List.of(Map.of("name", "A", "blocks",
                        Arrays.stream(exercises).map(e -> Map.of("exercise", e, "sets", 3, "reps", 10)).toList()))));
        if (customer != null) programme.put("customer", customer);
        return programme;
    }

    @Then("it is refused")
    public void refused() {
        answer.then().statusCode(400);
    }

    @Then("it is refused, and she/he is told why")
    public void refused_with_the_reason() {
        answer.then().statusCode(400);
        assertThat(answer.jsonPath().getString("detail")).isNotBlank();
    }
}
