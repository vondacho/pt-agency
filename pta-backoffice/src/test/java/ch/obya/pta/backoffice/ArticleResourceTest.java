package ch.obya.pta.backoffice;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

@QuarkusTest
@ConnectWireMock
@TestSecurity(user = "dana", roles = "staff")
class ArticleResourceTest {

    static final String PASS = "50000000-0000-0000-0000-000000000001";
    static final String SUMMER = "50000000-0000-0000-0000-000000000006";

    WireMock wiremock;

    static String article(String id, String name, LocalDate from, LocalDate to, String... profile) {
        var tags = String.join(",", java.util.Arrays.stream(profile).map(t -> "{\"name\":\"" + t + "\"}").toList());
        return """
                {"id":{"id":"%s"},"name":{"content":"%s"},"description":{"content":"About %s"},
                 "validity":{"from":"%s"%s},"price":{"value":1200.0},"profile":[%s],"grants":[{"name":"SESSION"}],"quota":null}"""
                .formatted(id, name, name, from, to == null ? "" : ",\"to\":\"" + to + "\"", tags);
    }

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        var today = LocalDate.now();
        wiremock.register(get(urlPathEqualTo("/articles")).willReturn(okJson("[%s,%s]".formatted(
                article(SUMMER, "Summer pass", today.minusYears(1), today.minusDays(30), "SUBSCRIPTION"),
                article(PASS, "Unlimited pass", today.minusYears(1), null, "SUBSCRIPTION", "ONE_YEAR")))));
        wiremock.register(get(urlPathEqualTo("/articles/" + PASS)).willReturn(okJson(article(PASS, "Unlimited pass", today.minusYears(1), null, "SUBSCRIPTION"))));
    }

    @Test
    void articles_are_listed_by_name_with_whether_they_are_on_sale() {
        given().when().get("/api/articles").then().statusCode(200)
                .body("name", contains("Summer pass", "Unlimited pass"),
                        "onSale", contains(false, true),
                        "[1].profile", contains("ONE_YEAR", "SUBSCRIPTION"),
                        "[1].price", equalTo(1200.0f));
    }

    @Test
    void a_new_article_is_sent_to_the_shop_in_its_format() {
        wiremock.register(post(urlPathEqualTo("/articles")).willReturn(okJson("{\"id\":\"%s\"}".formatted(PASS)).withStatus(201)));
        var from = LocalDate.now();

        given().contentType("application/json").header("X-PTA-Request", "1")
                .body("""
                        {"name":"Unlimited pass","description":"A year","validFrom":"%s","price":1200,
                         "profile":["subscription","ONE_YEAR"],"grants":["SESSION"],"quotaMax":null}""".formatted(from))
                .when().post("/api/articles")
                .then().statusCode(201).body("id", equalTo(PASS));

        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/articles")).withRequestBody(equalToJson("""
                {"name":{"content":"Unlimited pass"},"description":{"content":"A year"},"validity":{"from":"%s"},
                 "price":{"value":1200.0},"profile":[{"name":"SUBSCRIPTION"},{"name":"ONE_YEAR"}],"grants":[{"name":"SESSION"}]}"""
                .formatted(from), true, true)));
    }

    @Test
    void an_incomplete_article_is_refused_before_reaching_the_shop() {
        given().contentType("application/json").header("X-PTA-Request", "1").body("{\"name\":\"Nameless\"}")
                .when().post("/api/articles")
                .then().statusCode(400).body("detail", equalTo("Name, description, first day on sale and price are required."));
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/articles")));
    }

    @Test
    void the_shops_refusal_is_relayed_with_its_reason() {
        wiremock.register(post(urlPathEqualTo("/articles")).willReturn(aResponse().withStatus(409)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":409,\"code\":\"AlreadyExisting\",\"detail\":\"Article Unlimited pass already exists.\"}")));

        given().contentType("application/json").header("X-PTA-Request", "1")
                .body("{\"name\":\"Unlimited pass\",\"description\":\"A year\",\"validFrom\":\"2026-01-01\",\"price\":1}")
                .when().post("/api/articles")
                .then().statusCode(409).body("detail", equalTo("Article Unlimited pass already exists."));
    }

    @Test
    void an_article_is_closed_or_removed() {
        wiremock.register(delete(urlPathEqualTo("/articles/" + PASS)).willReturn(aResponse().withStatus(204)));
        given().header("X-PTA-Request", "1").when().delete("/api/articles/{id}", PASS).then().statusCode(204);
        given().header("X-PTA-Request", "1").queryParam("force", true).when().delete("/api/articles/{id}", PASS).then().statusCode(204);
        wiremock.verifyThat(deleteRequestedFor(urlPathEqualTo("/articles/" + PASS)).withQueryParam("force", WireMock.equalTo("false")));
        wiremock.verifyThat(deleteRequestedFor(urlPathEqualTo("/articles/" + PASS)).withQueryParam("force", WireMock.equalTo("true")));
    }

    @Test
    void the_shop_down_is_a_502() {
        wiremock.register(get(urlPathEqualTo("/articles")).willReturn(aResponse().withStatus(500)));
        given().when().get("/api/articles").then().statusCode(502).body("detail", equalTo("The articles are temporarily unavailable."));
        given().when().get("/api/articles/tags").then().statusCode(200).body("$", hasItem("PERSONAL_TRAINING"));
    }

    @Test
    void a_programme_sells_one_of_the_business_s_templates() {
        wiremock.register(get(urlPathEqualTo("/programs")).withQueryParam("templates", com.github.tomakehurst.wiremock.client.WireMock.equalTo("true"))
                .willReturn(okJson("[{\"id\":\"72000000-0000-0000-0000-000000000011\",\"title\":\"Dance fit, 4 weeks\",\"weeks\":4}]")));
        given().when().get("/api/articles/programs").then().statusCode(200)
                .body("title", contains("Dance fit, 4 weeks"), "[0].weeks", equalTo(4));

        wiremock.register(post(urlPathEqualTo("/articles")).willReturn(okJson("{\"id\":\"61000000-0000-0000-0000-000000000009\"}").withStatus(201)));
        wiremock.register(get(urlPathEqualTo("/articles/61000000-0000-0000-0000-000000000009")).willReturn(okJson("""
                {"id":{"id":"61000000-0000-0000-0000-000000000009"},"name":{"content":"Dance fit"},"description":{"content":"4 weeks"},
                 "validity":{"from":"2026-01-01"},"price":{"value":39.0},"profile":[{"name":"PROGRAM"}],"grants":[],
                 "program":"72000000-0000-0000-0000-000000000011"}""")));
        given().header("X-PTA-Request", "1").contentType("application/json").body("""
                        {"name":"Dance fit","description":"4 weeks","validFrom":"2026-01-01","price":39,"profile":["PROGRAM"],"grants":[],
                         "program":"72000000-0000-0000-0000-000000000011"}""")
                .when().post("/api/articles").then().statusCode(201).body("program", equalTo("72000000-0000-0000-0000-000000000011"));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/articles")).withRequestBody(
                com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath("$.program", com.github.tomakehurst.wiremock.client.WireMock.equalTo("72000000-0000-0000-0000-000000000011"))));
    }
}
