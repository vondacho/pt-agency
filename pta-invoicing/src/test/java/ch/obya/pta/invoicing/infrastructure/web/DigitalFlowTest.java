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

/** A customer buys a digital product or a pack of exercises: paid online, once, theirs to open for good. */
@QuarkusTest
@ConnectWireMock
class DigitalFlowTest {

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
        session = "cs_digital_" + UUID.randomUUID();
        wiremock.register(get(urlPathEqualTo("/customers/" + customer)).willReturn(okJson("{\"email\":{\"address\":\"alice@example.test\"}}")));
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"%s","url":"https://checkout.stripe.test/c/pay/p","status":"open","payment_status":"unpaid"}""".formatted(session))));
    }

    private void article(String tag, String more) {
        wiremock.register(get(urlPathEqualTo("/articles/" + article)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Warm-up"},"validity":{"from":"%s"},"price":{"value":12.0},
                 "profile":[{"name":"%s"}]%s}""".formatted(article, LocalDate.now().minusDays(1), tag, more))));
    }

    private void paid() {
        var payload = """
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"%s","payment_status":"paid"}}}"""
                .formatted(UUID.randomUUID(), session);
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(WEBHOOK_SECRET, now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);
    }

    private io.restassured.response.ValidatableResponse buy() {
        return as(FRANCOIS).contentType("application/json").body("""
                        {"customer":"%s","article":"%s","successUrl":"http://shop.test/orders/{order}","cancelUrl":"http://shop.test/shop","language":"fr"}"""
                        .formatted(customer, article))
                .when().post("/checkouts").then();
    }

    @Test
    void a_digital_product_is_theirs_once_paid_and_never_paid_twice() {
        article("DIGITAL", ",\"contents\":[{\"id\":\"%s\",\"title\":\"Video\",\"url\":\"https://vimeo.com/1\"}]".formatted(UUID.randomUUID()));
        as(FRANCOIS).when().get("/articles/{id}/sold", article).then().statusCode(200).body("sold", equalTo(false));
        String order = buy().statusCode(201).body("digital", equalTo(true), "amount", equalTo(1200)).extract().path("id");
        // not a subscription: pta-customer is not asked whether they hold one
        wiremock.verifyThat(0, getRequestedFor(urlPathMatching("/customers/.*/purchases/eligibility")));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")).withRequestBody(containing("ouvrir+dans+votre+compte")));
        // a checkout left open does not sell it
        as(FRANCOIS).when().get("/articles/{id}/sold", article).then().statusCode(200).body("sold", equalTo(false));

        paid();
        as(FRANCOIS).when().get("/customers/{id}/orders", customer).then().statusCode(200)
                .body("[0].id", equalTo(order), "[0].status", equalTo("ACTIVATED"), "[0].digital", equalTo(true));
        as(FRANCOIS).when().get("/orders/to-collect").then().statusCode(200).body("id", not(hasItem(order)));
        as(FRANCOIS).when().get("/articles/{id}/sold", article).then().statusCode(200).body("sold", equalTo(true));
        as(LUISA).when().get("/articles/{id}/sold", article).then().statusCode(200).body("sold", equalTo(false));

        buy().statusCode(409).body("code", equalTo("AlreadyBought"));
        customer = UUID.randomUUID();
        wiremock.register(get(urlPathEqualTo("/customers/" + customer)).willReturn(okJson("{\"email\":{\"address\":\"bob@example.test\"}}")));
        session = "cs_digital_" + UUID.randomUUID();
        buy().statusCode(201);
    }

    @Test
    void a_digital_product_with_nothing_to_open_is_not_sold() {
        article("DIGITAL", "");
        buy().statusCode(422).body("code", equalTo("NotForSale"));
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));
    }

    @Test
    void a_pack_of_exercises_is_opened_to_the_customer_once_paid() {
        var pack = UUID.randomUUID();
        article("EXERCISES", ",\"pack\":\"%s\"".formatted(pack));
        wiremock.register(post(urlPathEqualTo("/packs/%s/sold".formatted(pack))).willReturn(okJson("{}")));
        String order = buy().statusCode(201).body("pack", equalTo(pack.toString()), "digital", equalTo(false)).extract().path("id");
        wiremock.verifyThat(0, postRequestedFor(urlPathMatching("/packs/.*")));

        paid();
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/packs/%s/sold".formatted(pack)))
                .withHeader("X-PTA-Tenant", WireMock.equalTo(FRANCOIS))
                .withRequestBody(WireMock.equalToJson("{\"customer\":\"%s\",\"order\":\"%s\"}".formatted(customer, order))));
        as(FRANCOIS).queryParam("customer", customer).when().get("/orders/{id}", order).then().statusCode(200).body("status", equalTo("ACTIVATED"));
        buy().statusCode(409).body("code", equalTo("AlreadyBought"));
    }
}
