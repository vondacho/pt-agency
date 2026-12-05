package ch.obya.pta.backoffice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/** François' business (francois-marques in the tests) in the marketplace: its owner sells and buys packs. */
@QuarkusTest
@ConnectWireMock
class MarketplaceResourceTest {

    static final String LATIN = "73000000-0000-0000-0000-000000000011";

    WireMock wiremock;

    @BeforeEach
    void reset() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        wiremock.register(get(urlPathEqualTo("/tenants/francois-marques"))
                .willReturn(okJson("{\"id\":\"francois-marques\",\"name\":\"François Marques\",\"currency\":\"EUR\"}")));
        wiremock.register(get(urlPathEqualTo("/tenants/luisa-castaneda"))
                .willReturn(okJson("{\"id\":\"luisa-castaneda\",\"name\":\"Luisa Castañeda\",\"currency\":\"CHF\"}")));
    }

    @Test
    @TestSecurity(user = "francois", roles = {"staff", "owner"})
    void the_owner_writes_a_pack_priced_in_the_business_s_currency() {
        wiremock.register(post(urlPathEqualTo("/packs")).willReturn(okJson("{\"id\":\"p1\"}").withStatus(201)));
        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"title\":{\"en\":\"Strength\"},\"price\":29,\"currency\":\"XXX\",\"seller\":\"someone\"}")
                .when().post("/api/marketplace/packs").then().statusCode(201);
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/packs"))
                .withHeader("X-PTA-Tenant", WireMock.equalTo("francois-marques"))
                .withRequestBody(matchingJsonPath("$.seller", WireMock.absent()))
                .withRequestBody(matchingJsonPath("$.currency", WireMock.equalTo("EUR"))));
    }

    @Test
    @TestSecurity(user = "francois", roles = {"staff", "owner"})
    @OidcSecurity(claims = @Claim(key = "email", value = "francois@example.ch"))
    void the_owner_buys_another_business_s_pack_paid_to_the_seller() {
        wiremock.register(get(urlPathEqualTo("/marketplace/packs")).willReturn(okJson(
                "[{\"id\":\"%s\",\"seller\":\"luisa-castaneda\",\"title\":{\"en\":\"Latin cardio\"},\"price\":19,\"currency\":\"CHF\"}]".formatted(LATIN))));
        given().when().get("/api/marketplace/offers").then().statusCode(200).body("sellerName", contains("Luisa Castañeda"));

        wiremock.register(get(urlPathEqualTo("/platform/packs/" + LATIN)).willReturn(okJson("{\"id\":\"%s\",\"seller\":\"luisa-castaneda\"}".formatted(LATIN))));
        wiremock.register(post(urlPathEqualTo("/checkouts/licences")).willReturn(okJson(
                "{\"id\":\"b1000000-0000-0000-0000-000000000001\",\"status\":\"PENDING\",\"checkoutUrl\":\"https://checkout.stripe.test/c/pay/cs_1\"}").withStatus(201)));
        given().header("X-PTA-Request", "1").queryParam("language", "fr").when().post("/api/marketplace/offers/%s/buy".formatted(LATIN))
                .then().statusCode(200).body("url", equalTo("https://checkout.stripe.test/c/pay/cs_1"));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/checkouts/licences"))
                .withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda"))
                .withRequestBody(equalToJson("""
                        {"buyer":"francois-marques","pack":"%s","email":"francois@example.ch",
                         "successUrl":"https://office.test/marketplace?order={order}&seller=luisa-castaneda",
                         "cancelUrl":"https://office.test/marketplace?cancelled=1","language":"fr"}""".formatted(LATIN))));

        wiremock.register(get(urlPathEqualTo("/orders/b1000000-0000-0000-0000-000000000001")).willReturn(okJson(
                "{\"id\":\"b1000000-0000-0000-0000-000000000001\",\"status\":\"ACTIVATED\",\"articleName\":\"Latin cardio\",\"customer\":\"x\",\"checkoutUrl\":null}")));
        given().when().queryParam("seller", "luisa-castaneda").get("/api/marketplace/orders/b1000000-0000-0000-0000-000000000001").then().statusCode(200)
                .body("status", equalTo("ACTIVATED")).body("customer", org.hamcrest.Matchers.nullValue());
        wiremock.verifyThat(getRequestedFor(urlPathEqualTo("/orders/b1000000-0000-0000-0000-000000000001")).withQueryParam("buyer", WireMock.equalTo("francois-marques"))
                .withHeader("X-PTA-Tenant", WireMock.equalTo("luisa-castaneda")));
    }

    @Test
    @TestSecurity(user = "francois", roles = {"staff", "owner"})
    void a_seller_without_online_payments_says_so() {
        wiremock.register(get(urlPathEqualTo("/platform/packs/" + LATIN)).willReturn(okJson("{\"id\":\"%s\",\"seller\":\"luisa-castaneda\"}".formatted(LATIN))));
        wiremock.register(post(urlPathEqualTo("/checkouts/licences")).willReturn(aResponse().withStatus(503)
                .withHeader("Content-Type", "application/problem+json").withBody("{\"status\":503,\"code\":\"PaymentsNotConnected\"}")));
        given().header("X-PTA-Request", "1").when().post("/api/marketplace/offers/%s/buy".formatted(LATIN))
                .then().statusCode(503).body("detail", equalTo("This seller cannot take payments online yet."));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void is_the_owner_s() {
        given().when().get("/api/marketplace/packs").then().statusCode(403);
        given().when().get("/api/marketplace/offers").then().statusCode(403);
    }
}
