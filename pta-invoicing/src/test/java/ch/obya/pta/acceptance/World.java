package ch.obya.pta.acceptance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.spi.Connector;

import io.quarkiverse.cucumber.ScenarioScope;
import io.quarkus.vertx.VertxContextSupport;
import io.restassured.path.json.JsonPath;
import io.smallrye.reactive.messaging.memory.TestingConnector;
import io.vertx.core.json.JsonObject;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.invoicing.Tenancy;
import ch.obya.pta.invoicing.application.CheckoutService;
import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static io.restassured.RestAssured.given;

/** What one scenario has done so far: its client and what they went to pay for, in order; Stripe as the client sees it. */
@ScenarioScope
public class World {

    /** What François Marques sells, as pta-shopping's seed and examples know it. */
    static final String CARD = "50000000-0000-0000-0000-000000000004";
    static final String VIDEO_COURSE = "60000000-0000-0000-0000-000000000004";
    static final String PERSONAL_TRAINING = "10000000-0000-0000-0000-000000000001";

    @Inject
    CheckoutService service;
    @Inject
    OrderRepository orders;
    @Inject
    Tenants tenants;
    @Inject
    @Connector(TestingConnector.CONNECTOR)
    TestingConnector connector;

    // private: the steps hold a proxy of this bean, whose own fields are nobody's
    private final String client = UUID.randomUUID().toString();
    private final String slot = UUID.randomUUID().toString();
    private final List<String> placed = new ArrayList<>();

    String slot() {
        return slot;
    }

    /** What they went to pay for, the first order first. */
    List<String> placed() {
        return placed;
    }

    String placed(int which) {
        return placed.get(which);
    }

    /** The client opens the checkout of an article. */
    void goToPay(String article) {
        open("/checkouts", Map.of("customer", client, "article", article));
    }

    /** The client opens the checkout of a session in the slot held for them. */
    void goToPayTheSession() {
        open("/checkouts/appointments", Map.of("customer", client, "article", PERSONAL_TRAINING, "format", "REMOTE",
                "session", slot, "day", LocalDate.now().plusDays(7).toString()));
    }

    private void open(String checkout, Map<String, String> what) {
        var body = new HashMap<>(what);
        body.put("successUrl", "http://shop.test/payment?order={order}");
        body.put("cancelUrl", "http://shop.test/shop");
        placed.add(Tenancy.as(Tenancy.FRANCOIS).contentType("application/json").body(body)
                .post(checkout).then().statusCode(201).extract().path("id"));
    }

    /** On Stripe's page: pays by card or by bank reference, or leaves (nothing). */
    void onStripesPage(String order, String by) {
        given().urlEncodingEnabled(false).queryParam("by", by).post(stripe("/c/pay/cs_" + order)).then().statusCode(204);
    }

    /** Stripe tells pta-invoicing what became of a checkout, signed. */
    void stripeTells(String order, String type, String paymentStatus) {
        var payload = """
                {"id":"evt_%s","type":"%s","data":{"object":{"id":"cs_%s","payment_status":"%s","client_reference_id":"%s"}}}"""
                .formatted(UUID.randomUUID(), type, order, paymentStatus, order);
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign("whsec_test_dummy", now + "." + payload)))
                .body(payload).post("/webhooks/stripe").then().statusCode(200);
    }

    void paid(String order) {
        onStripesPage(order, "card");
        stripeTells(order, "checkout.session.completed", "paid");
    }

    /** The order as pta-invoicing tells it to the client's shop. */
    JsonPath order(String order) {
        return Tenancy.as(Tenancy.FRANCOIS).queryParam("customer", client).get("/orders/{id}", order)
                .then().statusCode(200).extract().jsonPath();
    }

    String status(String order) {
        return order(order).getString("status");
    }

    /** How many times Stripe gave the order's payment back. */
    int refunds(String order) {
        return given().urlEncodingEnabled(false).queryParam("payment_intent", "pi_cs_" + order).get(stripe("/v1/refunds"))
                .then().statusCode(200).extract().jsonPath().getList("data").size();
    }

    private static String stripe(String path) {
        return MicrocksResource.address("Stripe API") + path;
    }

    /** pta-booking's answer to whom would book the slot with their payment now. */
    int bookingTheSlot() {
        return booking().contentType("application/json").body(Map.of("participant", client, "payment", UUID.randomUUID().toString()))
                .post(MicrocksResource.address("Booking API") + "/appointments/" + slot + "/confirm").statusCode();
    }

    /** The slot is held for the client no more. */
    void slotLost() {
        booking().queryParam("participant", client)
                .delete(MicrocksResource.address("Booking API") + "/appointments/" + slot + "/hold").then().statusCode(204);
    }

    private static io.restassured.specification.RequestSpecification booking() {
        return given().urlEncodingEnabled(false).header("X-PTA-Tenant", Tenancy.FRANCOIS);
    }

    /** pta-booking tells that the session paid with the order was cancelled in time; done once pta-invoicing dealt with it. */
    void cancelled(String order) {
        var event = new JsonObject().put("id", UUID.randomUUID().toString()).put("type", "PaidBookingCancelled")
                .put("session", slot).put("participant", client).put("payment", order).put("tenant", Tenancy.FRANCOIS);
        var dealtWith = new CompletableFuture<Void>();
        connector.<Message<JsonObject>>incoming("booking-events").deliver(Message.of(event, () -> {
            dealtWith.complete(null);
            return CompletableFuture.completedFuture(null);
        }, failure -> {
            dealtWith.completeExceptionally(failure);
            return CompletableFuture.completedFuture(null);
        }));
        dealtWith.orTimeout(10, TimeUnit.SECONDS).join();
    }

    /** What pta-invoicing does each minute, by itself, for what is still to be given or refunded. */
    void aMinuteLater() {
        try {
            VertxContextSupport.subscribeAndAwait(() -> service.retryActivations());
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    /** The same, hours after what was tried last. */
    void hoursLater() {
        placed.forEach(id -> tenants.run(TenantId.of(Tenancy.FRANCOIS), () -> orders.findOne(UUID.fromString(id))
                .flatMap(o -> orders.save(o.gift(o.gift(), Instant.now().minus(Duration.ofHours(3)))))).await().atMost(Duration.ofSeconds(10)));
        aMinuteLater();
    }
}
