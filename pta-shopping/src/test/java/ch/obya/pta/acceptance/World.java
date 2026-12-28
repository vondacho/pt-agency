package ch.obya.pta.acceptance;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

import static ch.obya.pta.shopping.Tenancy.as;

/** What one scenario has done so far: Luisa's article it speaks of now, and the last answer. */
@ScenarioScope
public class World {

    /** Businesses of the scenarios only: the other tests count what the seeded ones sell. */
    static final String LUISA = "luisas-scenarios";
    static final String FRANCOIS = "francois-scenarios";

    static final LocalDate TODAY = LocalDate.now();
    /** On sale since long, for good. */
    static final Map<String, Object> ALWAYS = days(TODAY.minusYears(1), null);

    // a name is unique within a business: each scenario has its own
    private final String scenario = String.valueOf(System.nanoTime());

    private String article;
    private Response answer;

    /** The article the scenario speaks of; null: none yet. */
    String article() {
        return article;
    }

    Response answer() {
        return answer;
    }

    void answered(Response answer) {
        this.answer = answer;
    }

    static Map<String, Object> days(LocalDate from, LocalDate to) {
        var days = new HashMap<String, Object>(Map.of("from", from.toString()));
        if (to != null) days.put("to", to.toString());
        return days;
    }

    static List<Map<String, String>> tags(String... names) {
        return Arrays.stream(names).map(n -> Map.of("name", n)).toList();
    }

    String named(String name) {
        return name + " " + scenario;
    }

    /** An article as the back office sends it: {@code more} adds to it, or replaces. */
    Map<String, Object> article(String name, String tag, Map<String, Object> more) {
        var article = new HashMap<String, Object>(Map.of("name", Map.of("content", named(name)), "description", Map.of("content", "-"),
                "validity", ALWAYS, "price", Map.of("value", 24.0), "profile", tags(tag), "grants", List.of()));
        article.putAll(more);
        return article;
    }

    static Response create(String business, Map<String, Object> article) {
        return as(business).contentType("application/json").body(article).post("/articles");
    }

    /** Luisa sells it: the article the scenario speaks of from now on. */
    String sells(String name, String tag, Map<String, Object> more) {
        article = create(LUISA, article(name, tag, more)).then().statusCode(201).extract().path("id");
        return article;
    }

    void change(Map<String, Object> changed) {
        as(LUISA).contentType("application/json").body(changed).put("/articles/{id}", article).then().statusCode(204);
    }

    JsonPath read(String article) {
        return as(LUISA).get("/articles/{id}", article).then().statusCode(200).extract().jsonPath();
    }

    /** What the shop shows: the articles on sale today. */
    static JsonPath shop() {
        return as(LUISA).queryParam("onSale", true).get("/articles").then().statusCode(200).extract().jsonPath();
    }

    static boolean onSale(String article) {
        return shop().getList("id.id").contains(article);
    }

    static Response addLink(String article, String title, String url) {
        return as(LUISA).contentType("application/json").body(Map.of("title", title, "url", url)).post("/articles/{id}/contents/links", article);
    }

    Response addFile(String name, byte[] bytes) {
        return as(LUISA).contentType("application/octet-stream").queryParam("name", name).body(bytes).post("/articles/{id}/contents/files", article);
    }

    static List<Response> atTheSameTime(Supplier<Response> one, Supplier<Response> other) {
        var first = CompletableFuture.supplyAsync(one);
        var second = CompletableFuture.supplyAsync(other);
        return List.of(first.join(), second.join());
    }
}
