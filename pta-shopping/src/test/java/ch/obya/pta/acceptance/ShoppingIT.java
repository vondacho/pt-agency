package ch.obya.pta.acceptance;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.specification.RequestSpecification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

/**
 * The shop as it is deployed: an article sold, translated, opened by who bought it, changed and closed.
 */
@QuarkusIntegrationTest
@TestProfile(AsDeployed.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ShoppingIT {

    DevServicesContext services;

    private static final byte[] PDF = "%PDF-1.7 a plan".getBytes();
    private static final LocalDate TODAY = LocalDate.now();

    private static RequestSpecification lucia() {
        return AsDeployed.calledBy("pta-backoffice-portal", "lucia-nunez").contentType("application/json");
    }

    private static Map<String, Object> article(String name, String tag, Map<String, Object> more) {
        var article = new HashMap<String, Object>(Map.of(
                "name", Map.of("content", name, "translations", Map.of("fr", name + " (fr)")),
                "description", Map.of("content", "-"),
                "validity", Map.of("from", TODAY.minusYears(1).toString()),
                "price", Map.of("value", 24.0), "profile", List.of(Map.of("name", tag)), "grants", List.of()));
        article.putAll(more);
        return article;
    }

    private static String sells(Map<String, Object> article) {
        return lucia().body(article).post("/articles").then().statusCode(201).extract().path("id");
    }

    @Test
    @Order(1)
    void an_article_is_sold_changed_and_closed() {
        var pass = sells(article("Ten classes", "PASS", Map.of("grants", List.of(Map.of("name", "ZUMBA")), "quota", Map.of("min", 0, "max", 10))));
        var read = lucia().get("/articles/{id}", pass).then().statusCode(200).extract().jsonPath();
        assertThat(read.getString("name.content")).isEqualTo("Ten classes");
        assertThat(read.getList("grants.name")).asList().containsExactly("ZUMBA");
        assertThat(read.getInt("quota.max")).isEqualTo(10);

        lucia().body(article("Twelve classes", "PASS", Map.of("quota", Map.of("min", 0, "max", 12)))).put("/articles/{id}", pass).then().statusCode(204);
        lucia().queryParam("onSale", true).get("/articles").then().statusCode(200).body("name.content", hasItem("Twelve classes"));

        lucia().delete("/articles/{id}", pass).then().statusCode(204);
        lucia().queryParam("onSale", true).get("/articles").then().statusCode(200).body("name.content", not(hasItem("Twelve classes")));
    }

    @Test
    @Order(2)
    void a_digital_product_holds_a_file_and_a_link_and_is_offered_to_businesses() {
        var video = sells(article("Warm-up", "DIGITAL", Map.of("market", Map.of("clients", true, "businessPrice", 40))));
        var file = lucia().contentType("application/octet-stream").queryParam("name", "Plan.pdf").body(PDF)
                .post("/articles/{id}/contents/files", video).then().statusCode(201).extract().<String>path("id");
        lucia().body(Map.of("title", "The warm-up", "url", "https://vimeo.com/424242")).post("/articles/{id}/contents/links", video)
                .then().statusCode(201);

        assertThat(lucia().get("/articles/{id}/contents/{content}", video, file).then().statusCode(200).extract().asByteArray()).isEqualTo(PDF);
        AsDeployed.calledBy("pta-backoffice-portal", "fabien-gerard").get("/articles/offers").then().statusCode(200)
                .body("find { it.id == '" + video + "' }.seller", equalTo("lucia-nunez"));
    }

    @Test
    @Order(3)
    void a_mistake_is_explained() {
        lucia().body(article(" ", "PRODUCT", Map.of())).post("/articles").then().statusCode(400).body("code", equalTo("NameMissing"));
        lucia().body(article("Crate", "PRODUCT", Map.of("market", Map.of("clients", true, "businessPrice", 0)))).post("/articles")
                .then().statusCode(400);
        lucia().body(article("Warm-up", "DIGITAL", Map.of())).post("/articles").then().statusCode(409).body("code", equalTo("AlreadyExisting"));
    }

    @Test
    @Order(4)
    void who_calls_without_proving_it_is_refused() {
        io.restassured.RestAssured.given().header("X-PTA-Tenant", "lucia-nunez").get("/articles").then().statusCode(401);
    }

    /** Last: what the others wrote. */
    @Test
    @Order(Integer.MAX_VALUE)
    void every_kind_of_thing_kept_was_written() {
        AsDeployed.everyTableWasWritten(services);
    }
}
