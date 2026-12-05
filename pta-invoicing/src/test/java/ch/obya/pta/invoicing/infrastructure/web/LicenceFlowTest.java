package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;

import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.LUISA;
import static ch.obya.pta.invoicing.Tenancy.as;
import static io.restassured.RestAssured.given;

/** Luisa buys François' pack of exercises: paid to François, granted in pta-training (stubbed) once paid. */
@QuarkusTest
@ConnectWireMock
class LicenceFlowTest {

    static final String WEBHOOK_SECRET = "whsec_test_dummy";
    static final String SUCCESS = "http://office.test/marketplace?order={order}";
    static final String CANCEL = "http://office.test/marketplace";

    WireMock wiremock;
    UUID pack;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        pack = UUID.randomUUID();
    }

    private void packIs(String seller, String status, String price, String currency) {
        wiremock.register(get(urlPathEqualTo("/platform/packs/" + pack)).willReturn(okJson("""
                {"id":"%s","seller":"%s","title":{"en":"Strength basics","fr":"Bases de la force"},"price":%s,"currency":"%s","status":"%s"}"""
                .formatted(pack, seller, price, currency, status))));
    }

    private void luisaHolds(String packs) {
        wiremock.register(get(urlPathEqualTo("/licences")).withHeader("X-PTA-Tenant", equalTo(LUISA)).willReturn(okJson(packs)));
    }

    private io.restassured.response.ValidatableResponse buy(String seller, int status) {
        return buy(seller, LUISA, status);
    }

    private io.restassured.response.ValidatableResponse buy(String seller, String buyer, int status) {
        return as(seller).contentType("application/json")
                .body("""
                        {"buyer":"%s","pack":"%s","email":"luisa@example.test","successUrl":"%s","cancelUrl":"%s","language":"fr"}"""
                        .formatted(buyer, pack, SUCCESS, CANCEL))
                .when().post("/checkouts/licences").then().statusCode(status);
    }

    @Test
    void the_buyer_pays_the_seller_and_holds_the_pack_once_paid() {
        packIs(FRANCOIS, "PUBLISHED", "29.00", "CHF");
        luisaHolds("[]");
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"cs_pack","url":"https://checkout.stripe.test/c/pay/cs_pack","status":"open","payment_status":"unpaid"}""")));
        wiremock.register(post(urlPathEqualTo("/licences")).willReturn(okJson("{\"pack\":\"%s\",\"seller\":\"%s\"}".formatted(pack, FRANCOIS))));

        String order = buy(FRANCOIS, 201).body("status", org.hamcrest.Matchers.equalTo("PENDING")).body("buyer", org.hamcrest.Matchers.equalTo(LUISA))
                .body("amount", org.hamcrest.Matchers.equalTo(2900)).body("articleName", org.hamcrest.Matchers.equalTo("Bases de la force"))
                .body("checkoutUrl", org.hamcrest.Matchers.equalTo("https://checkout.stripe.test/c/pay/cs_pack")).extract().path("id");
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/v1/checkout/sessions"))
                .withRequestBody(containing("line_items%5B0%5D%5Bprice_data%5D%5Bunit_amount%5D=2900"))
                .withRequestBody(containing("customer_email=luisa%40example.test")));

        var payload = """
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"cs_pack","payment_status":"paid"}}}"""
                .formatted(UUID.randomUUID());
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(WEBHOOK_SECRET, now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);

        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/licences")).withHeader("X-PTA-Tenant", equalTo(LUISA))
                .withRequestBody(equalToJson("{\"pack\":\"%s\",\"order\":\"%s\"}".formatted(pack, order))));
        as(FRANCOIS).queryParam("buyer", LUISA).when().get("/orders/{id}", order).then().statusCode(200).body("status", org.hamcrest.Matchers.equalTo("ACTIVATED"));
        // not another business's order to read
        as(FRANCOIS).queryParam("buyer", "someone-else").when().get("/orders/{id}", order).then().statusCode(404);
    }

    @Test
    void refuses_a_pack_not_offered_or_held_already_before_any_payment() {
        packIs(FRANCOIS, "WITHDRAWN", "29.00", "CHF");
        luisaHolds("[]");
        buy(FRANCOIS, 422).body("code", org.hamcrest.Matchers.equalTo("PackNotOffered"));

        packIs(FRANCOIS, "PUBLISHED", "29.00", "CHF");
        luisaHolds("[{\"pack\":\"%s\",\"seller\":\"%s\"}]".formatted(pack, FRANCOIS));
        buy(FRANCOIS, 409).body("code", org.hamcrest.Matchers.equalTo("PackHeld"));

        // its own pack
        buy(FRANCOIS, FRANCOIS, 422).body("code", org.hamcrest.Matchers.equalTo("PackNotOffered"));
        // asked of another seller than the pack's: not theirs to sell
        packIs(LUISA, "PUBLISHED", "29.00", "CHF");
        luisaHolds("[]");
        buy(FRANCOIS, "someone", 404).body("code", org.hamcrest.Matchers.equalTo("UnknownPack"));

        wiremock.register(get(urlPathEqualTo("/platform/packs/" + pack)).willReturn(aResponse().withStatus(404)));
        buy(FRANCOIS, 404).body("code", org.hamcrest.Matchers.equalTo("UnknownPack"));
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));
    }

    @Test
    void refuses_a_price_in_another_currency_than_the_sellers() {
        packIs(FRANCOIS, "PUBLISHED", "29.00", "EUR");
        luisaHolds("[]");
        buy(FRANCOIS, 422).body("detail", org.hamcrest.Matchers.containsString("priced in EUR"));
    }
}
