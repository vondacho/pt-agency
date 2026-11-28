package ch.obya.pta.backoffice;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

@QuarkusTest
@ConnectWireMock
@TestSecurity(user = "dana", roles = "staff")
class CustomersAndRequestsTest {

    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    static final String BOB = "20000000-0000-0000-0000-00000000000b";
    static final String PASS = "50000000-0000-0000-0000-000000000001";
    static final String REQUEST = "80000000-0000-0000-0000-000000000001";

    WireMock wiremock;

    static String customer(String id, String first, String last, String email, String city) {
        return """
                {"id":{"id":"%s"},"salutation":"Ms","firstName":{"content":"%s"},"lastName":{"content":"%s"},
                 "birth":{"date":"1990-04-12"},"gender":"FEMALE","delivery":{"streetNo":"Rue du Lac 12","zip":"1003","city":"%s","country":"CH"},
                 "email":{"address":"%s"},"phone":{"number":"+41791234567"}}""".formatted(id, first, last, city, email);
    }

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        wiremock.register(get(urlPathEqualTo("/customers")).willReturn(okJson("[%s,%s]".formatted(
                customer(BOB, "Bob", "Keller", "bob@example.ch", "Zurich"),
                customer(ALICE, "Alice", "Martin", "alice@example.ch", "Lausanne")))));
        wiremock.register(get(urlPathEqualTo("/articles")).willReturn(okJson("""
                [{"id":{"id":"%s"},"name":{"content":"Unlimited pass"}}]""".formatted(PASS))));
    }

    @Test
    void customers_are_listed_by_name_and_found_by_part_of_their_name_or_email() {
        given().when().get("/api/customers").then().statusCode(200).body("lastName", contains("Keller", "Martin"));
        given().queryParam("q", "mart").when().get("/api/customers").then().statusCode(200).body("firstName", contains("Alice"));
        given().queryParam("q", "BOB@").when().get("/api/customers").then().statusCode(200).body("city", contains("Zurich"));
        given().queryParam("q", "nobody").when().get("/api/customers").then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    void a_customer_comes_with_their_subscriptions_and_requests_named() {
        var today = LocalDate.now();
        wiremock.register(get(urlPathEqualTo("/customers/" + ALICE)).willReturn(okJson(customer(ALICE, "Alice", "Martin", "alice@example.ch", "Lausanne"))));
        wiremock.register(get(urlPathEqualTo("/customers/%s/subscriptions".formatted(ALICE))).willReturn(okJson("""
                [{"id":{"id":"40000000-0000-0000-0000-000000000001"},"articleId":{"id":"%s"},
                  "validity":{"from":"%s","to":"%s"},"credits":0}]""".formatted(PASS, today.minusDays(30), today.plusDays(335)))));
        wiremock.register(get(urlPathEqualTo("/customers/%s/subscription-requests".formatted(ALICE))).willReturn(okJson("""
                [{"id":"%s","articleId":"%s","requestedAt":"2026-11-01T10:00:00Z","status":"CONFIRMED"}]""".formatted(REQUEST, PASS))));

        given().when().get("/api/customers/{id}", ALICE).then().statusCode(200)
                .body("firstName", equalTo("Alice"), "delivery.city", equalTo("Lausanne"),
                        "subscriptions[0].articleName", equalTo("Unlimited pass"), "subscriptions[0].active", equalTo(true),
                        "requests[0].articleName", equalTo("Unlimited pass"), "requests[0].status", equalTo("CONFIRMED"));
    }

    @Test
    void unknown_customer_is_a_404() {
        wiremock.register(get(urlPathEqualTo("/customers/" + BOB)).willReturn(aResponse().withStatus(404)));
        given().when().get("/api/customers/{id}", BOB).then().statusCode(404);
    }

    @Test
    void pending_requests_are_listed_with_their_customer_and_article_and_confirmed() {
        wiremock.register(get(urlPathEqualTo("/subscription-requests")).willReturn(okJson("""
                [{"id":"%s","articleId":"%s","requestedAt":"2026-11-27T09:00:00Z","status":"PENDING",
                  "customerId":"%s","firstName":"Bob","lastName":"Keller","email":"bob@example.ch"}]""".formatted(REQUEST, PASS, BOB))));
        wiremock.register(post(urlPathEqualTo("/customers/%s/subscription-requests/%s/confirmation".formatted(BOB, REQUEST)))
                .willReturn(okJson("{\"id\":\"%s\",\"status\":\"CONFIRMED\"}".formatted(REQUEST))));

        given().when().get("/api/subscription-requests").then().statusCode(200)
                .body("[0].customerName", equalTo("Bob Keller"), "[0].articleName", equalTo("Unlimited pass"), "[0].email", equalTo("bob@example.ch"));

        var from = LocalDate.now().plusDays(1);
        given().header("X-PTA-Request", "1").queryParam("from", from.toString())
                .when().post("/api/subscription-requests/{c}/{r}/confirmation", BOB, REQUEST)
                .then().statusCode(200).body("status", equalTo("CONFIRMED"));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/customers/%s/subscription-requests/%s/confirmation".formatted(BOB, REQUEST)))
                .withQueryParam("from", WireMock.equalTo(from.toString())));
    }
}
