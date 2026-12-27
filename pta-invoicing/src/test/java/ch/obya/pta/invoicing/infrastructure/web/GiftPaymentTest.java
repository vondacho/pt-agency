package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.response.ValidatableResponse;

import ch.obya.pta.invoicing.application.CheckoutService;
import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.domain.Order;
import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.LUISA;
import static ch.obya.pta.invoicing.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notContaining;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

/**
 * Paying for a gift: the shop's price, whoever offers it; its link leaves once paid, however long the mail server is
 * down; refunded while it is not used. pta-shopping, pta-customer and Stripe stubbed.
 */
@QuarkusTest
@ConnectWireMock
class GiftPaymentTest {

    WireMock wiremock;

    @Inject
    CheckoutService service;
    @Inject
    OrderRepository orders;
    @Inject
    ch.obya.pta.common.tenant.Tenants tenants;

    UUID gift;
    UUID pass;
    String coach;
    String session;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        gift = UUID.randomUUID();
        pass = UUID.randomUUID();
        coach = "account-" + UUID.randomUUID();
        article(120.0, null);
        stripeCreates("cs_" + UUID.randomUUID());
        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(okJson("{\"id\":\"re_1\",\"status\":\"succeeded\"}")));
        kept("COACH", coach, "UNPAID", null);
        told(200);
        wiremock.register(delete(urlPathEqualTo("/gifts/" + gift)).willReturn(aResponse().withStatus(204)));
    }

    private void article(Double price, LocalDate to) {
        wiremock.register(get(urlPathEqualTo("/articles/" + pass)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Ten sessions"},"validity":{"from":"2025-01-01"%s},%s"profile":[{"name":"PASS"}]}"""
                .formatted(pass, to == null ? "" : ",\"to\":\"" + to + "\"", price == null ? "" : "\"price\":{\"value\":" + price + "},"))));
    }

    private void stripeCreates(String cs) {
        session = cs;
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"%s","url":"https://checkout.stripe.test/%s","status":"open","payment_status":"unpaid"}""".formatted(cs, cs))));
        stripeSays("open", "unpaid");
    }

    private void stripeSays(String status, String payment) {
        wiremock.register(get(urlPathEqualTo("/v1/checkout/sessions/" + session)).willReturn(okJson("""
                {"id":"%s","status":"%s","payment_status":"%s","payment_intent":"pi_1"}""".formatted(session, status, payment))));
    }

    /** What pta-customer holds. */
    private void kept(String kind, String giver, String state, String payment) {
        wiremock.register(get(urlPathEqualTo("/gifts/" + gift)).willReturn(okJson("""
                {"id":"%s","address":"bea@example.test","giver":{"kind":"%s","id":"%s","name":"Ana"},"item":{"article":"%s","name":"Ten sessions"},"state":"%s"%s}"""
                .formatted(gift, kind, giver, pass, state, payment == null ? "" : ",\"payment\":\"" + payment + "\""))));
    }

    /** How pta-customer answers to being told of the payment. */
    private void told(int status) {
        wiremock.register(put(urlPathMatching("/gifts/%s/payment/.*".formatted(gift))).willReturn(status == 200 ? okJson("{}") : aResponse().withStatus(status)));
    }

    private ValidatableResponse checkout(String giver) {
        return as(FRANCOIS).contentType("application/json").body("""
                        {"gift":"%s","giver":"%s","email":"ana@example.test","successUrl":"http://www.test/gifts?order={order}","cancelUrl":"http://www.test/gifts","language":"fr"}"""
                        .formatted(gift, giver))
                .when().post("/checkouts/gifts").then();
    }

    private String opened() {
        return checkout(coach).statusCode(201).extract().path("id");
    }

    private void paid() {
        stripeSays("complete", "paid");
        var payload = """
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"%s","payment_status":"paid"}}}"""
                .formatted(UUID.randomUUID(), session);
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign("whsec_test_dummy", now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);
    }

    private String status(String order) {
        return as(FRANCOIS).when().get("/orders/{id}?account={a}", order, coach).then().statusCode(200).extract().path("status");
    }

    private ValidatableResponse refund(String order) {
        return as(FRANCOIS).when().post("/orders/{id}/gift-refund", order).then();
    }

    @Test
    void a_coach_pays_the_shops_price_and_the_link_leaves_once() {
        var order = checkout(coach).statusCode(201).body("amount", is(12000), "gift", is(gift.toString()), "checkoutUrl", notNullValue())
                .extract().<String>path("id");
        paid();
        paid(); // Stripe may tell it again
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("ACTIVATED");

        wiremock.verifyThat(1, putRequestedFor(urlPathEqualTo("/gifts/%s/payment/%s".formatted(gift, order))).withHeader("X-PTA-Tenant", equalTo(FRANCOIS)));
        wiremock.verifyThat(0, putRequestedFor(urlPathMatching("/customers/.*")));
        wiremock.verifyThat(0, getRequestedFor(urlPathMatching("/customers/.*/eligibility")));
        // whom it is for is nothing Stripe has to know
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")).withRequestBody(containing("unit_amount%5D=12000"))
                .withRequestBody(containing("customer_email=ana%40example.test")).withRequestBody(containing("Un+cadeau")).withRequestBody(notContaining("bea")));
        as(FRANCOIS).when().get("/orders/gifts").then().statusCode(200).body("id", hasItem(order));
        as(LUISA).when().get("/orders/gifts").then().statusCode(200).body("id", not(hasItem(order)));
        as(FRANCOIS).when().get("/orders/{id}?account=someone-else", order).then().statusCode(404);
    }

    @Test
    void a_client_pays_as_themselves_whatever_they_hold() {
        var client = UUID.randomUUID();
        kept("CUSTOMER", client.toString(), "UNPAID", null);
        wiremock.register(get(urlPathEqualTo("/customers/" + client)).willReturn(okJson("{\"email\":{\"address\":\"alice@example.test\"}}")));
        var order = checkout(client.toString()).statusCode(201).body("customer", is(client.toString())).extract().<String>path("id");
        as(FRANCOIS).when().get("/customers/{id}/orders", client).then().statusCode(200).body("[0].id", is(order), "[0].gift", is(gift.toString()));
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")).withRequestBody(containing("customer_email=alice%40example.test")));
    }

    @Test
    void a_checkout_still_open_is_the_one_returned() {
        var first = opened();
        checkout(coach).statusCode(201).body("id", is(first));
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));

        stripeSays("expired", "unpaid");
        stripeCreatesAnother();
        checkout(coach).statusCode(201).body("id", not(is(first)));
        org.assertj.core.api.Assertions.assertThat(status(first)).isEqualTo("EXPIRED");

        // paid, and pta-customer not told yet
        stripeSays("complete", "paid");
        checkout(coach).statusCode(409).body("code", is("GiftNotPayable"));
    }

    private void stripeCreatesAnother() {
        var former = session;
        stripeCreates("cs_" + UUID.randomUUID());
        wiremock.register(get(urlPathEqualTo("/v1/checkout/sessions/" + former)).willReturn(okJson("""
                {"id":"%s","status":"expired","payment_status":"unpaid"}""".formatted(former))));
    }

    @Test
    void only_the_giver_pays_what_is_to_be_paid() {
        checkout("someone-else").statusCode(404).body("code", is("UnknownGift"));
        kept("OWNER", coach, "SENT", null);
        checkout(coach).statusCode(409);
        kept("COACH", coach, "CANCELLED", null);
        checkout(coach).statusCode(409);
        kept("COACH", coach, "UNPAID", null);
        article(null, null);
        checkout(coach).statusCode(422);
        article(120.0, LocalDate.now().minusDays(1));
        checkout(coach).statusCode(422);
        wiremock.register(get(urlPathEqualTo("/gifts/" + gift)).willReturn(aResponse().withStatus(404)));
        checkout(coach).statusCode(404);
        wiremock.register(get(urlPathEqualTo("/gifts/" + gift)).willReturn(aResponse().withStatus(500)));
        checkout(coach).statusCode(502);
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));
    }

    @Test
    void leaves_once_the_mail_server_is_back_however_long() throws Throwable {
        told(502);
        var order = opened();
        paid();
        for (int i = 0; i < Order.MAX_ATTEMPTS + 2; i++) VertxContextSupport.subscribeAndAwait(() -> service.retryActivations());
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("PAID");
        wiremock.verifyThat(Order.MAX_ATTEMPTS, putRequestedFor(urlPathMatching("/gifts/.*"))); // then less often

        told(200);
        VertxContextSupport.subscribeAndAwait(() -> tenants.run(ch.obya.pta.common.tenant.TenantId.of(FRANCOIS), () ->
                orders.findOne(UUID.fromString(order)).flatMap(o -> orders.save(o.gift(gift, Instant.now().minusSeconds(3700))))));
        VertxContextSupport.subscribeAndAwait(() -> service.retryActivations());
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("ACTIVATED");
    }

    @Test
    void the_payment_of_a_gift_cancelled_meanwhile_is_given_back() {
        told(409);
        var order = opened();
        paid();
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("REFUNDED");
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/refunds")).withHeader("Idempotency-Key", equalTo("refund-" + order)));
        wiremock.verifyThat(0, deleteRequestedFor(urlPathMatching("/gifts/.*")));
    }

    @Test
    void and_again_when_stripe_failed_then() throws Throwable {
        told(404);
        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(aResponse().withStatus(500)));
        var order = opened();
        paid();
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("PAID");
        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(okJson("{\"id\":\"re_1\"}")));
        VertxContextSupport.subscribeAndAwait(() -> tenants.run(ch.obya.pta.common.tenant.TenantId.of(FRANCOIS), () ->
                orders.findOne(UUID.fromString(order)).flatMap(o -> orders.save(o.gift(gift, Instant.now().minusSeconds(3700))))));
        VertxContextSupport.subscribeAndAwait(() -> service.retryActivations());
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("REFUNDED");
    }

    @Test
    void is_cancelled_then_refunded_again_when_stripe_failed_in_between() {
        var order = opened();
        refund(order).statusCode(409); // not paid
        paid();
        kept("COACH", coach, "SENT", order);
        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(aResponse().withStatus(500)));
        refund(order).statusCode(502);
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("ACTIVATED");

        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(okJson("{\"id\":\"re_1\"}")));
        as(LUISA).when().post("/orders/{id}/gift-refund", order).then().statusCode(404);
        refund(order).statusCode(200).body("status", is("REFUNDED"));
        refund(order).statusCode(200);
        wiremock.verifyThat(2, deleteRequestedFor(urlPathEqualTo("/gifts/" + gift)));
        wiremock.verifyThat(2, postRequestedFor(urlPathEqualTo("/v1/refunds")));
    }

    @Test
    void once_used_is_not_refunded() {
        var order = opened();
        paid();
        kept("COACH", coach, "USED", order);
        wiremock.register(delete(urlPathEqualTo("/gifts/" + gift)).willReturn(aResponse().withStatus(409)));
        refund(order).statusCode(409).body("code", is("GiftNotRefundable"));
        org.assertj.core.api.Assertions.assertThat(status(order)).isEqualTo("ACTIVATED");
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/refunds")));
    }

    @Test
    void a_second_payment_leaves_the_gift_of_the_first() {
        var order = opened();
        paid();
        kept("COACH", coach, "SENT", UUID.randomUUID().toString());
        refund(order).statusCode(200).body("status", is("REFUNDED"));
        wiremock.verifyThat(0, deleteRequestedFor(urlPathMatching("/gifts/.*")));
        as(FRANCOIS).when().get("/customers/{id}/orders", UUID.randomUUID()).then().body("", empty());
    }
}
