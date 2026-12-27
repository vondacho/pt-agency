package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;

import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.LUISA;
import static ch.obya.pta.invoicing.Tenancy.as;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

/** A customer buys a physical product in the shop: paid online, it waits at the studio until handed over. */
@QuarkusTest
@ConnectWireMock
class ProductFlowTest {

    static final String WEBHOOK_SECRET = "whsec_test_dummy";

    WireMock wiremock;
    UUID customer;
    UUID article;
    String session;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        customer = UUID.randomUUID();
        article = UUID.randomUUID();
        session = "cs_product_" + UUID.randomUUID();
        product(false);
        wiremock.register(get(urlPathEqualTo("/customers/" + customer)).willReturn(okJson("{\"email\":{\"address\":\"alice@example.test\"}}")));
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"%s","url":"https://checkout.stripe.test/c/pay/p","status":"open","payment_status":"unpaid"}""".formatted(session))));
    }

    private void product(boolean soldOut) {
        wiremock.register(get(urlPathEqualTo("/articles/" + article)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Steel bottle"},"validity":{"from":"%s"},"price":{"value":24.0},
                 "profile":[{"name":"PRODUCT"}],"soldOut":%s}""".formatted(article, LocalDate.now().minusDays(1), soldOut))));
    }

    private io.restassured.response.ValidatableResponse buy() {
        return as(FRANCOIS).contentType("application/json").body("""
                        {"customer":"%s","article":"%s","successUrl":"http://shop.test/orders/{order}","cancelUrl":"http://shop.test/shop","language":"fr"}"""
                        .formatted(customer, article))
                .when().post("/checkouts").then();
    }

    @Test
    void a_product_paid_online_waits_until_handed_over() {
        String order = buy().statusCode(201).body("product", equalTo(true), "amount", equalTo(2400)).extract().path("id");
        // not a subscription: pta-customer is not asked whether they hold one
        wiremock.verifyThat(0, getRequestedFor(urlPathMatching("/customers/.*/purchases/eligibility")));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/v1/checkout/sessions"))
                .withRequestBody(containing("retirer+au+studio")));
        // not paid yet: nothing to hand over
        as(FRANCOIS).when().get("/orders/to-collect").then().statusCode(200).body("id", not(hasItem(order)));
        as(FRANCOIS).when().post("/orders/{id}/hand-over", order).then().statusCode(409).body("code", equalTo("NothingToCollect"));

        var payload = """
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"%s","payment_status":"paid"}}}"""
                .formatted(UUID.randomUUID(), session);
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(WEBHOOK_SECRET, now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);

        // no subscription is made of it
        wiremock.verifyThat(0, postRequestedFor(urlPathMatching("/customers/.*")));
        as(FRANCOIS).when().get("/orders/to-collect").then().statusCode(200).body("id", hasItem(order));
        as(LUISA).when().get("/orders/to-collect").then().statusCode(200).body("id", not(hasItem(order)));
        as(LUISA).when().post("/orders/{id}/hand-over", order).then().statusCode(404);

        String at = as(FRANCOIS).when().post("/orders/{id}/hand-over", order).then().statusCode(200)
                .body("status", equalTo("ACTIVATED"), "handedOverAt", notNullValue()).extract().path("handedOverAt");
        as(FRANCOIS).when().get("/orders/to-collect").then().statusCode(200).body("id", not(hasItem(order)));
        as(FRANCOIS).when().get("/customers/{id}/orders", customer).then().statusCode(200).body("[0].handedOverAt", notNullValue());
        org.assertj.core.api.Assertions.assertThat(at).isNotBlank();
    }

    @Test
    void a_product_sold_out_cannot_be_bought() {
        product(true);
        buy().statusCode(409).body("code", equalTo("SoldOut"), "detail", equalTo("Steel bottle is sold out."));
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));
    }
}
