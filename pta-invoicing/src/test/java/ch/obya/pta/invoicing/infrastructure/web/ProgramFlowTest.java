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

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.as;
import static io.restassured.RestAssured.given;

/** A customer buys a programme in the shop: once paid, pta-training (stubbed) makes their own copy of the template. */
@QuarkusTest
@ConnectWireMock
class ProgramFlowTest {

    static final String WEBHOOK_SECRET = "whsec_test_dummy";

    WireMock wiremock;
    UUID customer;
    UUID article;
    UUID template;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        customer = UUID.randomUUID();
        article = UUID.randomUUID();
        template = UUID.randomUUID();
        wiremock.register(get(urlPathEqualTo("/articles/" + article)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Strong back"},"validity":{"from":"%s"},"price":{"value":49.0},
                 "profile":[{"name":"PROGRAM"}],"program":"%s"}""".formatted(article, LocalDate.now().minusDays(1), template))));
        wiremock.register(get(urlPathEqualTo("/customers/" + customer)).willReturn(okJson("{\"email\":{\"address\":\"alice@example.test\"}}")));
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"cs_prog","url":"https://checkout.stripe.test/c/pay/cs_prog","status":"open","payment_status":"unpaid"}""")));
        wiremock.register(post(urlPathEqualTo("/programs/%s/sold".formatted(template))).willReturn(okJson("{\"id\":\"%s\"}".formatted(UUID.randomUUID()))));
    }

    @Test
    void the_customer_pays_and_gets_their_own_copy_of_the_template() {
        String order = as(FRANCOIS).contentType("application/json").body("""
                        {"customer":"%s","article":"%s","successUrl":"http://shop.test/orders/{order}","cancelUrl":"http://shop.test/shop"}"""
                        .formatted(customer, article))
                .when().post("/checkouts").then().statusCode(201)
                .body("program", org.hamcrest.Matchers.equalTo(template.toString()), "amount", org.hamcrest.Matchers.equalTo(4900))
                .extract().path("id");
        // not a subscription: pta-customer is not asked whether they hold one
        wiremock.verifyThat(0, getRequestedFor(urlPathMatching("/customers/.*/purchases/eligibility")));

        var payload = """
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"cs_prog","payment_status":"paid"}}}"""
                .formatted(UUID.randomUUID());
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(WEBHOOK_SECRET, now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);

        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/programs/%s/sold".formatted(template)))
                .withHeader("X-PTA-Tenant", equalTo(FRANCOIS))
                .withRequestBody(equalToJson("{\"customer\":\"%s\",\"order\":\"%s\"}".formatted(customer, order))));
        as(FRANCOIS).queryParam("customer", customer).when().get("/orders/{id}", order).then().statusCode(200)
                .body("status", org.hamcrest.Matchers.equalTo("ACTIVATED"));
    }
}
