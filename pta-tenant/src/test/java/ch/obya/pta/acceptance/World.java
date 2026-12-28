package ch.obya.pta.acceptance;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

import static io.restassured.RestAssured.given;

/** What one scenario has done so far: the last answer. */
@ScenarioScope
public class World {

    /** How often what happens at the same moment is tried. */
    static final int TRIES = 20;

    // a short name and an address belong to one business: each scenario has its own
    private final String scenario = Long.toString(System.nanoTime(), 36);

    private String business;
    private Response answer;

    /** The short name of the business the scenario speaks of now. */
    String business() {
        return business;
    }

    Response answer() {
        return answer;
    }

    void answered(Response answer) {
        this.answer = answer;
    }

    String named(String name) {
        return name + "-" + scenario;
    }

    String address(String portal) {
        return portal + "." + scenario + ".example";
    }

    /** Registered or changed by the platform: the business the scenario speaks of from now on. */
    String registers(String name, Map<String, Object> more) {
        business = named(name);
        var body = new HashMap<String, Object>(Map.of("name", name));
        body.putAll(more);
        put(business, body).then().statusCode(201);
        return business;
    }

    String luciasBusiness() {
        return registers("lucia", Map.of("hosts", List.of(host(address("lucia"), "WWW")),
                "brand", Map.of("languages", List.of("fr"), "tagline", Map.of("fr", "Dansez"))));
    }

    static Map<String, String> host(String address, String portal) {
        return Map.of("host", address, "portal", portal);
    }

    static Response put(String business, Map<String, ?> body) {
        return given().contentType("application/json").body(body).put("/tenants/{id}", business);
    }

    static JsonPath read(String business) {
        return given().get("/tenants/{id}", business).then().statusCode(200).extract().jsonPath();
    }

    static Response at(String address, String portal) {
        return given().queryParam("portal", portal).get("/tenants/by-host/{host}", address);
    }

    static Response remove(String business) {
        return given().delete("/tenants/{id}", business);
    }

    static Response addFile(String business, String name, byte[] bytes) {
        return given().contentType("application/octet-stream").body(bytes).put("/tenants/{id}/assets/{name}", business, name);
    }

    static Response file(String business, String name) {
        return given().get("/tenants/{id}/assets/{name}", business, name);
    }

    static List<Response> atTheSameTime(Supplier<Response> one, Supplier<Response> other) {
        var first = CompletableFuture.supplyAsync(one);
        var second = CompletableFuture.supplyAsync(other);
        return List.of(first.join(), second.join());
    }
}
