package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.enterprise.inject.Any;
import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.reactive.messaging.memory.TestingConnector;
import io.vertx.core.json.JsonObject;

import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.as;
import static io.restassured.RestAssured.given;

/**
 * Paying for a session booked in a slot held in pta-booking: priced by format, booked once paid, refunded when the
 * slot is lost or the session cancelled in time. pta-shopping, pta-booking, pta-customer and Stripe stubbed.
 */
@QuarkusTest
@ConnectWireMock
class AppointmentCheckoutTest {

    static final String SUCCESS = "http://www.test/book/paid?order={order}";
    static final String CANCEL = "http://www.test/book?payment=cancelled";

    WireMock wiremock;

    @Inject
    @org.eclipse.microprofile.reactive.messaging.spi.Connector(io.smallrye.reactive.messaging.memory.TestingConnector.CONNECTOR)
    TestingConnector connector;

    UUID customer;
    UUID personal;
    UUID session;
    LocalDate day;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        customer = UUID.randomUUID();
        personal = UUID.randomUUID();
        session = UUID.randomUUID();
        day = LocalDate.now().plusDays(10);
        wiremock.register(get(urlPathEqualTo("/articles/" + personal)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Personal training"},"validity":{"from":"2026-01-01"},
                 "price":{"value":90.0},"profile":[{"name":"SESSION"}],
                 "appointment":{"durationMinutes":60,"formats":[{"format":"HOME","price":110.0},{"format":"REMOTE","price":70.0}],"maxPeople":1}}"""
                .formatted(personal))));
        wiremock.register(get(urlPathEqualTo("/customers/" + customer)).willReturn(okJson("{\"email\":{\"address\":\"bob@example.test\"}}")));
        wiremock.register(delete(urlPathEqualTo("/appointments/%s/hold".formatted(session))).willReturn(aResponse().withStatus(204)));
    }

    private void stripeCreates(String cs) {
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"%s","url":"https://checkout.stripe.test/c/pay/%s","status":"open","payment_status":"unpaid"}""".formatted(cs, cs))));
        wiremock.register(get(urlPathEqualTo("/v1/checkout/sessions/" + cs)).willReturn(okJson("""
                {"id":"%s","status":"complete","payment_status":"paid","payment_intent":"pi_%s"}""".formatted(cs, cs))));
        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(okJson("{\"id\":\"re_1\",\"status\":\"succeeded\"}")));
    }

    private String checkout(String format, int status) {
        return as(FRANCOIS).contentType("application/json").body("""
                        {"customer":"%s","article":"%s","format":"%s","session":"%s","day":"%s","successUrl":"%s","cancelUrl":"%s","language":"pt"}"""
                        .formatted(customer, personal, format, session, day, SUCCESS, CANCEL))
                .when().post("/checkouts/appointments")
                .then().statusCode(status).extract().path(status == 201 ? "id" : "detail");
    }

    private void notify(String type, String cs, String paymentStatus) {
        var payload = """
                {"id":"evt_%s","type":"%s","data":{"object":{"id":"%s","payment_status":"%s"}}}"""
                .formatted(UUID.randomUUID(), type, cs, paymentStatus);
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign("whsec_test_dummy", now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);
    }

    private void orderIs(String order, String status) {
        as(FRANCOIS).queryParam("customer", customer).when().get("/orders/{id}", order)
                .then().statusCode(200).body("status", org.hamcrest.Matchers.equalTo(status));
    }

    @Test
    void a_session_is_charged_its_formats_price_and_booked_once_paid() {
        stripeCreates("cs_appt");
        wiremock.register(post(urlPathEqualTo("/appointments/%s/confirm".formatted(session))).willReturn(okJson("{}")));

        var order = checkout("REMOTE", 201);
        as(FRANCOIS).queryParam("customer", customer).when().get("/orders/{id}", order).then().statusCode(200)
                .body("amount", org.hamcrest.Matchers.equalTo(7000), "appointment", org.hamcrest.Matchers.equalTo(session.toString()),
                        "format", org.hamcrest.Matchers.equalTo("REMOTE"));
        checkout("GYM", 422);

        notify("checkout.session.completed", "cs_appt", "paid");
        orderIs(order, "ACTIVATED");
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/appointments/%s/confirm".formatted(session)))
                .withRequestBody(containing("\"participant\":\"" + customer + "\""))
                .withRequestBody(containing("\"payment\":\"" + order + "\"")));
    }

    @Test
    void a_slot_lost_before_the_payment_is_refunded_at_once() {
        stripeCreates("cs_lost");
        wiremock.register(post(urlPathEqualTo("/appointments/%s/confirm".formatted(session)))
                .willReturn(aResponse().withStatus(409).withHeader("Content-Type", "application/json").withBody("{\"code\":\"SlotNotFree\"}")));

        var order = checkout("HOME", 201);
        notify("checkout.session.completed", "cs_lost", "paid");

        orderIs(order, "REFUNDED");
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/refunds"))
                .withHeader("Idempotency-Key", equalTo("refund-" + order))
                .withRequestBody(containing("payment_intent=pi_cs_lost")));
    }

    @Test
    void an_abandoned_checkout_sets_the_slot_free() {
        stripeCreates("cs_gone");
        checkout("HOME", 201);
        notify("checkout.session.expired", "cs_gone", "unpaid");
        wiremock.verifyThat(1, deleteRequestedFor(urlPathEqualTo("/appointments/%s/hold".formatted(session))));
    }

    @Test
    void a_paid_session_cancelled_in_time_is_refunded_once() throws InterruptedException {
        stripeCreates("cs_cancel");
        wiremock.register(post(urlPathEqualTo("/appointments/%s/confirm".formatted(session))).willReturn(okJson("{}")));
        var order = checkout("REMOTE", 201);
        notify("checkout.session.completed", "cs_cancel", "paid");
        orderIs(order, "ACTIVATED");

        var events = connector.incoming("booking-events");
        var message = new JsonObject().put("id", UUID.randomUUID().toString()).put("type", "PaidBookingCancelled")
                .put("session", session.toString()).put("participant", customer.toString()).put("payment", order);
        events.deliver(message);
        events.deliver(message.copy().put("id", UUID.randomUUID().toString())); // delivered again
        for (int i = 0; i < 50 && !"REFUNDED".equals(as(FRANCOIS).queryParam("customer", customer).when().get("/orders/{id}", order)
                .then().extract().path("status")); i++) Thread.sleep(100);

        orderIs(order, "REFUNDED");
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/refunds")));
    }
}
