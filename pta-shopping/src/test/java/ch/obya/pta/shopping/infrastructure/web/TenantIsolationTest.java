package ch.obya.pta.shopping.infrastructure.web;

import static ch.obya.pta.shopping.Tenancy.FABIEN;
import static ch.obya.pta.shopping.Tenancy.LUCIA;
import static ch.obya.pta.shopping.Tenancy.as;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/** Two businesses share pta-shopping: neither sees nor touches the other's articles. */
@TestHTTPEndpoint(ArticleResource.class)
@QuarkusTest
class TenantIsolationTest {

    static final String ZUMBA = "11000000-0000-0000-0000-000000000001";
    static final String UNLIMITED_PASS = "50000000-0000-0000-0000-000000000001";

    @Test
    void each_business_lists_its_own_catalogue_only() {
        as(LUCIA).when().get()
                .then().statusCode(200)
                .body("id.id", hasItem(ZUMBA), "id.id", not(hasItem(UNLIMITED_PASS)));
        as(FABIEN).when().get()
                .then().statusCode(200)
                .body("id.id", hasItem(UNLIMITED_PASS), "id.id", not(hasItem(ZUMBA)));
    }

    @Test
    void another_business_article_is_unknown_even_by_its_id() {
        as(FABIEN).when().get("/{id}", ZUMBA).then().statusCode(404);
        as(FABIEN).when().get("/{id}/subscriptions", ZUMBA).then().statusCode(404);
        as(FABIEN).queryParam("price", 1.0).when().patch("/{id}", ZUMBA).then().statusCode(404);
        as(FABIEN).queryParam("force", true).when().delete("/{id}", ZUMBA).then().statusCode(404);

        as(LUCIA).when().get("/{id}", ZUMBA)
                .then().statusCode(200).body("name.content", equalTo("Zumba"), "price.value", equalTo(20.0f));
    }

    @Test
    void passes_give_access_within_their_business() {
        as(LUCIA).when().get("/{id}/subscriptions", ZUMBA)
                .then().statusCode(200)
                .body("id", containsInAnyOrder("51000000-0000-0000-0000-000000000001", "51000000-0000-0000-0000-000000000002",
                        "51000000-0000-0000-0000-000000000003"));
    }

    @Test
    void a_name_is_unique_within_a_business_only() {
        var name = "Stretching " + System.nanoTime();
        var body = """
                {"name":{"content":"%s"},"description":{"content":"-"},
                 "validity":{"from":"2026-01-01"},"price":{"value":15.0},"profile":[{"name":"SESSION"}],"grants":[]}"""
                .formatted(name);
        as(FABIEN).contentType("application/json").body(body).when().post().then().statusCode(201);
        as(LUCIA).contentType("application/json").body(body).when().post().then().statusCode(201);
        as(LUCIA).contentType("application/json").body(body).when().post().then().statusCode(409);
    }

    @Test
    void a_call_without_business_is_refused() {
        given().when().get().then().statusCode(400)
                .contentType("application/problem+json").body("detail", containsString("X-PTA-Tenant"));
        given().header("X-PTA-Tenant", "Not A Slug").when().get().then().statusCode(400);
    }
}
