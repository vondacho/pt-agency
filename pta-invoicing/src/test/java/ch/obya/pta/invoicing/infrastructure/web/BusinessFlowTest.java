package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;

import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.LUISA;
import static ch.obya.pta.invoicing.Tenancy.as;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

/** Luisa's business buys a product, then a digital product, of François'. */
@QuarkusTest
@ConnectWireMock
class BusinessFlowTest {

    WireMock wiremock;
    UUID article;
    String session;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        article = UUID.randomUUID();
        checkout();
    }

    private void checkout() {
        session = "cs_business_" + UUID.randomUUID();
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"%s","url":"https://checkout.stripe.test/c/pay/p","status":"open","payment_status":"unpaid"}""".formatted(session))));
    }

    private void article(String tag, String more) {
        wiremock.register(get(urlPathEqualTo("/articles/" + article)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Crate of bottles"},"validity":{"from":"%s"},"price":{"value":24.0},
                 "profile":[{"name":"%s"}]%s}""".formatted(article, LocalDate.now().minusDays(1), tag, more))));
    }

    private void paid() {
        var payload = """
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"%s","payment_status":"paid"}}}"""
                .formatted(UUID.randomUUID(), session);
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(DigitalFlowTest.WEBHOOK_SECRET, now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);
    }

    private ValidatableResponse buy(String buyer) {
        return as(FRANCOIS).contentType("application/json").body("""
                        {"buyer":"%s","article":"%s","email":"luisa@example.test","language":"fr",
                         "successUrl":"http://office.test/marketplace?order={order}","cancelUrl":"http://office.test/marketplace"}"""
                        .formatted(buyer, article))
                .when().post("/checkouts/businesses").then();
    }

    @Test
    void a_product_waits_at_the_sellers_studio_and_may_be_bought_again() {
        article("PRODUCT", ",\"market\":{\"clients\":false,\"businessPrice\":180.0}");
        String order = buy(LUISA).statusCode(201).body("amount", equalTo(18000), "buyer", equalTo(LUISA), "product", equalTo(true)).extract().path("id");
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")).withRequestBody(containing("retirer+au+studio")));
        as(LUISA).when().get("/purchases").then().statusCode(200).body("order.id", not(hasItem(order)));

        paid();
        as(LUISA).when().get("/purchases").then().statusCode(200)
                .body("find { it.order.id == '%s' }.seller".formatted(order), equalTo(FRANCOIS));
        as(FRANCOIS).when().get("/purchases").then().statusCode(200).body("order.id", not(hasItem(order)));
        as(FRANCOIS).when().get("/orders/to-collect").then().statusCode(200).body("find { it.id == '%s' }.buyer".formatted(order), equalTo(LUISA));
        as(LUISA).when().get("/orders/to-collect").then().statusCode(200).body("id", not(hasItem(order)));
        as(FRANCOIS).when().post("/orders/{id}/hand-over", order).then().statusCode(200);
        checkout();
        buy(LUISA).statusCode(201);

        // not in François' shop: a customer cannot buy it
        as(FRANCOIS).contentType("application/json").body("""
                        {"customer":"%s","article":"%s","successUrl":"http://shop.test/o","cancelUrl":"http://shop.test/shop"}"""
                        .formatted(UUID.randomUUID(), article))
                .when().post("/checkouts").then().statusCode(422).body("code", equalTo("NotForSale"));
    }

    @Test
    void a_digital_product_is_the_buyers_once_paid_and_bought_once() {
        article("DIGITAL", ",\"contents\":[{\"title\":\"Video\"}],\"market\":{\"clients\":true,\"businessPrice\":40.0}");
        String order = buy(LUISA).statusCode(201).body("digital", equalTo(true), "amount", equalTo(4000)).extract().path("id");
        paid();
        // nothing for pta-training to grant
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/licences")));
        as(FRANCOIS).queryParam("buyer", LUISA).when().get("/orders/{id}", order).then().statusCode(200).body("status", equalTo("ACTIVATED"));
        as(FRANCOIS).when().get("/articles/{id}/sold", article).then().statusCode(200).body("sold", equalTo(true));
        buy(LUISA).statusCode(409).body("code", equalTo("BusinessHolds"));
    }

    @Test
    void refuses_what_is_not_offered_to_businesses() {
        article("PRODUCT", "");
        buy(LUISA).statusCode(422).body("code", equalTo("NotForBusinesses"));
        article("PRODUCT", ",\"market\":{\"clients\":true,\"businessPrice\":180.0}");
        buy(FRANCOIS).statusCode(422).body("code", equalTo("NotForBusinesses"));
        article("PRODUCT", ",\"soldOut\":true,\"market\":{\"clients\":true,\"businessPrice\":180.0}");
        buy(LUISA).statusCode(409).body("code", equalTo("SoldOut"));
        article("DIGITAL", ",\"market\":{\"clients\":true,\"businessPrice\":40.0}");
        buy(LUISA).statusCode(422).body("code", equalTo("NotForBusinesses"));
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));
    }
}
