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

import ch.obya.pta.invoicing.application.CheckoutService;
import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.LUISA;
import static ch.obya.pta.invoicing.Tenancy.as;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.nullValue;

/**
 * Buying online through the real service and database, with pta-shopping, pta-customer and Stripe stubbed by
 * WireMock. Webhooks are signed with the test profile's dummy secret.
 */
@QuarkusTest
@ConnectWireMock
class CheckoutFlowTest {

    static final String WEBHOOK_SECRET = "whsec_test_dummy";
    static final String SUCCESS = "http://www.test/shop/payment?order={order}";
    static final String CANCEL = "http://www.test/shop?payment=cancelled";

    WireMock wiremock;

    @Inject
    CheckoutService service;

    UUID customer;
    UUID monthly;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        customer = UUID.randomUUID();
        monthly = UUID.randomUUID();
        article(monthly, "Monthly group pass", 139.0, "SUBSCRIPTION", LocalDate.now().minusYears(1), null);
        wiremock.register(get(urlPathEqualTo("/customers/%s/purchases/eligibility".formatted(customer)))
                .willReturn(okJson("{\"possible\":true}")));
        wiremock.register(get(urlPathEqualTo("/customers/" + customer))
                .willReturn(okJson("{\"email\":{\"address\":\"alice@example.test\"}}")));
        wiremock.register(put(urlPathMatching("/customers/%s/purchases/.*".formatted(customer)))
                .willReturn(okJson("{\"status\":\"CONFIRMED\"}")));
    }

    private void article(UUID id, String name, Double price, String kind, LocalDate from, LocalDate to) {
        wiremock.register(get(urlPathEqualTo("/articles/" + id)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"%s"},"validity":{"from":"%s"%s},%s"profile":[{"name":"%s"}]}"""
                .formatted(id, name, from, to == null ? "" : ",\"to\":\"" + to + "\"",
                        price == null ? "" : "\"price\":{\"value\":" + price + "},", kind))));
    }

    private void stripeCreates(String session) {
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"%s","url":"https://checkout.stripe.test/c/pay/%s","status":"open","payment_status":"unpaid"}"""
                .formatted(session, session))));
    }

    private String checkout(UUID article, LocalDate start, int status) {
        return as(FRANCOIS).contentType("application/json")
                .body("""
                        {"customer":"%s","article":"%s","startDate":"%s","successUrl":"%s","cancelUrl":"%s"}"""
                        .formatted(customer, article, start, SUCCESS, CANCEL))
                .when().post("/checkouts")
                .then().statusCode(status)
                .extract().path(status == 201 ? "id" : "detail");
    }

    private void notify(String type, String session, String paymentStatus, int status) {
        var payload = """
                {"id":"evt_%s","type":"%s","data":{"object":{"id":"%s","payment_status":"%s"}}}"""
                .formatted(UUID.randomUUID(), type, session, paymentStatus);
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(WEBHOOK_SECRET, now + "." + payload)))
                .body(payload)
                .when().post("/webhooks/stripe")
                .then().statusCode(status);
    }

    private void orderIs(String order, String status) {
        as(FRANCOIS).queryParam("customer", customer).when().get("/orders/{id}", order)
                .then().statusCode(200).body("status", org.hamcrest.Matchers.equalTo(status));
    }

    @Test
    void a_checkout_charges_the_catalogue_price_and_returns_to_the_shop() {
        stripeCreates("cs_price");
        var start = LocalDate.now().plusDays(3);

        var order = checkout(monthly, start, 201);

        as(FRANCOIS).queryParam("customer", customer).when().get("/orders/{id}", order)
                .then().statusCode(200)
                .body("status", org.hamcrest.Matchers.equalTo("PENDING"),
                        "amount", org.hamcrest.Matchers.equalTo(13900),
                        "currency", org.hamcrest.Matchers.equalTo("chf"),
                        "articleName", org.hamcrest.Matchers.equalTo("Monthly group pass"),
                        "startDate", org.hamcrest.Matchers.equalTo(start.toString()),
                        "checkoutUrl", org.hamcrest.Matchers.equalTo("https://checkout.stripe.test/c/pay/cs_price"));
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions"))
                .withHeader("Authorization", equalTo("Bearer sk_test_dummy"))
                .withHeader("Idempotency-Key", equalTo("checkout-" + order))
                .withRequestBody(containing("line_items%5B0%5D%5Bprice_data%5D%5Bunit_amount%5D=13900"))
                .withRequestBody(containing("line_items%5B0%5D%5Bprice_data%5D%5Bcurrency%5D=chf"))
                .withRequestBody(containing("client_reference_id=" + order))
                .withRequestBody(containing("customer_email=alice%40example.test"))
                .withRequestBody(containing("success_url=" + java.net.URLEncoder.encode(SUCCESS.replace("{order}", order), java.nio.charset.StandardCharsets.UTF_8))));
    }

    @Test
    void the_checkout_speaks_the_customers_language_without_imposing_payment_methods() {
        stripeCreates("cs_lang");
        var order = as(FRANCOIS).contentType("application/json")
                .body("""
                        {"customer":"%s","article":"%s","successUrl":"%s","cancelUrl":"%s","language":"PT"}"""
                        .formatted(customer, monthly, SUCCESS, CANCEL))
                .when().post("/checkouts")
                .then().statusCode(201).extract().<String>path("id");
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions"))
                .withHeader("Idempotency-Key", equalTo("checkout-" + order))
                .withRequestBody(containing("locale=pt"))
                .withRequestBody(containing("description%5D=In%C3%ADcio+a+" + LocalDate.now()))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.notContaining("payment_method_types")));
    }

    @Test
    void a_paid_checkout_activates_the_subscription_once() {
        stripeCreates("cs_paid");
        var order = checkout(monthly, LocalDate.now(), 201);

        notify("checkout.session.completed", "cs_paid", "paid", 200);
        notify("checkout.session.completed", "cs_paid", "paid", 200); // Stripe may send it again

        orderIs(order, "ACTIVATED");
        wiremock.verifyThat(1, putRequestedFor(urlPathEqualTo("/customers/%s/purchases/%s".formatted(customer, order)))
                .withRequestBody(containing("\"articleId\":\"%s\"".formatted(monthly)))
                // the notification names no business: the order's is passed on to pta-customer
                .withHeader("X-PTA-Tenant", equalTo(FRANCOIS)));
    }

    @Test
    void an_order_is_unknown_in_another_business() {
        stripeCreates("cs_other_business");
        var order = checkout(monthly, LocalDate.now(), 201);

        as(LUISA).when().get("/orders/{id}", order).then().statusCode(404);
        as(LUISA).when().get("/customers/{id}/orders", customer).then().statusCode(200).body("", org.hamcrest.Matchers.empty());
        as(FRANCOIS).when().get("/orders/{id}", order).then().statusCode(200);
        given().when().get("/orders/{id}", order).then().statusCode(400);
    }

    @Test
    void an_abandoned_checkout_expires() {
        stripeCreates("cs_expired");
        var order = checkout(monthly, LocalDate.now(), 201);

        notify("checkout.session.expired", "cs_expired", "unpaid", 200);

        orderIs(order, "EXPIRED");
        wiremock.verifyThat(0, putRequestedFor(urlPathMatching("/customers/.*/purchases/.*")));
    }

    @Test
    void notifications_must_be_signed_and_unknown_checkouts_are_ignored() {
        given().contentType("application/json").header("Stripe-Signature", "t=1,v1=00").body("{}")
                .when().post("/webhooks/stripe").then().statusCode(400);
        given().contentType("application/json").body("{}")
                .when().post("/webhooks/stripe").then().statusCode(400);
        notify("checkout.session.completed", "cs_of_another_application", "paid", 200);
    }

    @Test
    void a_failed_activation_is_retried_until_the_subscription_exists() throws Throwable {
        stripeCreates("cs_retry");
        var order = checkout(monthly, LocalDate.now(), 201);
        wiremock.register(put(urlPathMatching("/customers/%s/purchases/.*".formatted(customer))).willReturn(aResponse().withStatus(503)));

        notify("checkout.session.completed", "cs_retry", "paid", 200);
        orderIs(order, "PAID");
        as(FRANCOIS).queryParam("status", "PAID").when().get("/orders")
                .then().statusCode(200)
                .body("find { it.id == '%s' }.lastError".formatted(order), org.hamcrest.Matchers.notNullValue());

        wiremock.register(put(urlPathMatching("/customers/%s/purchases/.*".formatted(customer))).willReturn(okJson("{}")));
        // as the scheduler does: on a Vert.x context
        io.quarkus.vertx.VertxContextSupport.subscribeAndAwait(() -> service.retryActivations());
        orderIs(order, "ACTIVATED");
    }

    @Test
    void coming_back_before_the_notification_settles_the_order_with_stripe() {
        stripeCreates("cs_back");
        var order = checkout(monthly, LocalDate.now(), 201);
        wiremock.register(get(urlPathEqualTo("/v1/checkout/sessions/cs_back")).willReturn(okJson("""
                {"id":"cs_back","status":"complete","payment_status":"paid"}""")));

        orderIs(order, "ACTIVATED");
    }

    @Test
    void only_articles_on_sale_with_a_price_and_not_already_held_can_be_bought() {
        var ended = UUID.randomUUID();
        article(ended, "Summer pass", 249.0, "SUBSCRIPTION", LocalDate.now().minusYears(1), LocalDate.now().minusDays(30));
        var session = UUID.randomUUID();
        article(session, "Bootcamp", 25.0, "SESSION", LocalDate.now().minusYears(1), null);
        var free = UUID.randomUUID();
        article(free, "Open day", null, "PASS", LocalDate.now().minusYears(1), null);
        wiremock.register(get(urlPathEqualTo("/articles/00000000-0000-0000-0000-000000000000")).willReturn(aResponse().withStatus(404)));

        checkout(ended, LocalDate.now(), 422);
        checkout(session, LocalDate.now(), 422);
        checkout(free, LocalDate.now(), 422);
        checkout(UUID.fromString("00000000-0000-0000-0000-000000000000"), LocalDate.now(), 422);
        checkout(monthly, LocalDate.now().minusDays(1), 422);
        checkout(monthly, LocalDate.now().plusDays(CheckoutService.MAX_DAYS_AHEAD + 1), 422);

        var until = LocalDate.now().plusMonths(1);
        wiremock.register(get(urlPathEqualTo("/customers/%s/purchases/eligibility".formatted(customer)))
                .willReturn(okJson("{\"possible\":false,\"heldUntil\":\"%s\"}".formatted(until))));
        var detail = checkout(monthly, LocalDate.now(), 409);
        org.assertj.core.api.Assertions.assertThat(detail).startsWith("You already hold Monthly group pass until ");
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));
    }

    @Test
    void a_trial_is_not_sold_to_who_has_already_been_a_customer() {
        var trial = UUID.randomUUID();
        article(trial, "Trial class", 10.0, "PASS", LocalDate.now().minusYears(1), null);
        wiremock.register(get(urlPathEqualTo("/customers/%s/purchases/eligibility".formatted(customer)))
                .willReturn(okJson("{\"possible\":false,\"reason\":\"TRIAL_TAKEN\"}")));
        var detail = checkout(trial, LocalDate.now(), 409);
        org.assertj.core.api.Assertions.assertThat(detail)
                .isEqualTo("Trial class is for newcomers, to try: you have already been a customer.");
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/checkout/sessions")));
        as(FRANCOIS).when().get("/customers/{id}/orders", customer).then().statusCode(200)
                .body("size()", org.hamcrest.Matchers.equalTo(0));
    }

    @Test
    void a_customer_sees_only_their_own_orders() {
        stripeCreates("cs_own");
        var order = checkout(monthly, LocalDate.now(), 201);

        as(FRANCOIS).queryParam("customer", UUID.randomUUID()).when().get("/orders/{id}", order).then().statusCode(404);
        as(FRANCOIS).when().get("/customers/{id}/orders", customer)
                .then().statusCode(200)
                .body("[0].id", org.hamcrest.Matchers.equalTo(order), "[0].lastError", nullValue());
    }

    @Test
    void stripe_unavailable_answers_502_and_the_order_cannot_be_paid() {
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(aResponse().withStatus(500)));
        checkout(monthly, LocalDate.now(), 502);
        as(FRANCOIS).when().get("/customers/{id}/orders", customer)
                .then().statusCode(200).body("[0].status", org.hamcrest.Matchers.equalTo("FAILED"));
    }

    @Test
    void availability_tells_whether_payment_is_configured() {
        as(FRANCOIS).when().get("/checkouts/availability").then().statusCode(200).body("available", org.hamcrest.Matchers.equalTo(true));
    }
}
