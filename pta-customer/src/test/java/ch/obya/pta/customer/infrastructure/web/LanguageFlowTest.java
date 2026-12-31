package ch.obya.pta.customer.infrastructure.web;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import static org.hamcrest.Matchers.equalTo;

/** The language a client uses on the site, told by the portal. */
@QuarkusTest
class LanguageFlowTest {

    @Test
    void one_the_platform_speaks_of_a_client_it_knows() {
        var bob = RestAssured.given().header("X-PTA-Tenant", "fabien-gerard").contentType(ContentType.JSON)
                .body("""
                        {"salutation": "Mr", "firstName": {"content": "Bob"}, "lastName": {"content": "Speaks"}, "birth": {"date": "1990-01-01"},
                         "gender": "MALE", "delivery": {"streetNo": "R 1", "zip": "1000", "city": "Lausanne", "country": "CH"},
                         "email": {"address": "%s@example.ch"}}""".formatted(UUID.randomUUID()))
                .post("/customers").then().statusCode(201).extract().<String>path("id");
        speaks("fabien-gerard", bob, "de").statusCode(204);
        speaks("fabien-gerard", bob, "de").statusCode(204);
        RestAssured.given().header("X-PTA-Tenant", "fabien-gerard").get("/customers/{id}", bob).then().statusCode(200).body("language", equalTo("de"));
        speaks("fabien-gerard", bob, "it").statusCode(400).body("code", equalTo("LanguageUnknown"));
        speaks("fabien-gerard", bob, "").statusCode(400);
        speaks("fabien-gerard", UUID.randomUUID().toString(), "de").statusCode(404);
        speaks("lucia-nunez", bob, "de").statusCode(404);
    }

    static ValidatableResponse speaks(String business, String client, String language) {
        return RestAssured.given().header("X-PTA-Tenant", business).contentType(ContentType.JSON).body(Map.of("language", language))
                .put("/customers/{id}/language", client).then();
    }
}
