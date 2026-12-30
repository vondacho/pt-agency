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
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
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

    /** What Fabien Gérard sells, as pta-shopping's seed and examples know it. */
    static final String CARD = "50000000-0000-0000-0000-000000000004";
    static final String VIDEO_COURSE = "60000000-0000-0000-0000-000000000004";
    static final String UNLIMITED_PASS = "50000000-0000-0000-0000-000000000001";
    static final String TRIAL_WEEK = "50000000-0000-0000-0000-000000000005";
    static final String PERSONAL_TRAINING = "10000000-0000-0000-0000-000000000001";

    /** What Lucia Núñez sells, to clients and to other businesses. */
    static final String LUCIAS_CARD = "51000000-0000-0000-0000-000000000001";
    static final String BOTTLE = "61000000-0000-0000-0000-000000000002";
    static final String T_SHIRT = "61000000-0000-0000-0000-000000000003";
    static final String LUCIAS_PACK = "73000000-0000-0000-0000-000000000011";

    /** None of its exercises is left. */
    static final String EMPTIED_PACK = "73000000-0000-0000-0000-000000000012";

    /** pta-customer's Alice: whose the gifts of its examples are. */
    static final String ALICE = "20000000-0000-0000-0000-00000000000a";

    static final String LUCIAS_ACCOUNT = "acct_" + Tenancy.LUCIA;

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
    private String client = UUID.randomUUID().toString();
    private String shop = Tenancy.FABIEN;
    // a business pta-tenant does not know: another in each scenario
    private final String buyer = "studio-" + UUID.randomUUID().toString().substring(0, 8);
    private final String slot = UUID.randomUUID().toString();
    private final List<String> placed = new ArrayList<>();

    String slot() {
        return slot;
    }

    String client() {
        return client;
    }

    void clientIs(String client) {
        this.client = client;
    }

    /** The business that buys from another. */
    String buyer() {
        return buyer;
    }

    /** The next purchases are made at Lucia's, whose account takes payments. */
    void atLucias() {
        shop = Tenancy.LUCIA;
        setsItsAccountUp();
        accountIs(true);
    }

    /** The shop's business asks for a Stripe account, or goes on setting it up. */
    void setsItsAccountUp() {
        shop = Tenancy.LUCIA;
        shop().body(Map.of("email", "lucia@example.ch", "country", "CH", "returnUrl", "http://office.test/payments", "refreshUrl", "http://office.test/payments"))
                .post("/payments/account/onboarding").then().statusCode(200);
    }

    /** Stripe tells whether Lucia's account is ready. */
    void accountIs(boolean ready) {
        notified("""
                {"id":"evt_%s","type":"account.updated","account":"%2$s","data":{"object":{"id":"%2$s","charges_enabled":%3$s,"details_submitted":%3$s,"payouts_enabled":%3$s}}}"""
                .formatted(UUID.randomUUID(), LUCIAS_ACCOUNT, ready));
    }

    /** As the shop's business. */
    RequestSpecification shop() {
        return Tenancy.as(shop).contentType("application/json");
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
        opened(tryToPay(article));
    }

    Response tryToPay(String article) {
        return tryToPay("/checkouts", Map.of("customer", client, "article", article));
    }

    /** Another business opens the checkout of an article of the shop. */
    void businessGoesToPay(String article) {
        opened(tryToPay("/checkouts/businesses", Map.of("buyer", buyer, "article", article)));
    }

    /** Another business opens the checkout of a pack of exercises of the shop. */
    Response businessTriesToPay(String pack) {
        return tryToPay("/checkouts/licences", Map.of("buyer", buyer, "pack", pack));
    }

    Response tryToPayGift(String gift, String giver) {
        return tryToPay("/checkouts/gifts", Map.of("gift", gift, "giver", giver));
    }

    /** The client opens the checkout of a session in the slot held for them. */
    void goToPayTheSession() {
        opened(tryToPayTheSession());
    }

    Response tryToPayTheSession() {
        return tryToPay("/checkouts/appointments", Map.of("customer", client, "article", PERSONAL_TRAINING, "format", "REMOTE",
                "session", slot, "day", LocalDate.now().plusDays(7).toString()));
    }

    private Response tryToPay(String checkout, Map<String, String> what) {
        var body = new HashMap<>(what);
        body.put("successUrl", "http://shop.test/payment?order={order}");
        body.put("cancelUrl", "http://shop.test/shop");
        return shop().body(body).post(checkout);
    }

    void opened(Response checkout) {
        placed.add(checkout.then().statusCode(201).extract().path("id"));
    }

    /** On Stripe's page: pays by card or by bank reference, or leaves (nothing). */
    void onStripesPage(String order, String by) {
        given().urlEncodingEnabled(false).queryParam("by", by).post(stripe("/c/pay/cs_" + order)).then().statusCode(204);
    }

    /** Stripe tells pta-invoicing what became of a checkout, signed. */
    void stripeTells(String order, String type, String paymentStatus) {
        notified("""
                {"id":"evt_%s","type":"%s","data":{"object":{"id":"cs_%s","payment_status":"%s","client_reference_id":"%s"}}}"""
                .formatted(UUID.randomUUID(), type, order, paymentStatus, order));
    }

    private static void notified(String payload) {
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
        return shop().queryParam("customer", client).get("/orders/{id}", order)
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

    /** The latest checkout opened at Stripe, whoever's. */
    static String latestCheckout() {
        return given().urlEncodingEnabled(false).get(stripe("/v1/checkout/sessions")).then().statusCode(200).extract().path("data[0].id");
    }

    /** The order's payment as Stripe knows it on an account: Lucia's, or the platform's own (null). */
    Response payment(String order, String account) {
        var request = given().urlEncodingEnabled(false);
        if (account != null) request.header("Stripe-Account", account);
        return request.get(stripe("/v1/payment_intents/pi_cs_" + order));
    }

    /** What the platform gave back of its fee on the order, in centimes. */
    int feeGivenBack(String order) {
        return given().urlEncodingEnabled(false).queryParam("charge", "ch_cs_" + order).get(stripe("/v1/application_fees"))
                .then().statusCode(200).extract().path("data[0].amount_refunded");
    }

    /** A call of the shop's business to pta-customer or pta-training, as its portals make them. */
    RequestSpecification calling() {
        return calling(shop);
    }

    static RequestSpecification calling(String business) {
        return given().urlEncodingEnabled(false).header("X-PTA-Tenant", business).contentType("application/json");
    }

    static String customers(String path) {
        return MicrocksResource.address("Customer API") + path;
    }

    static String training(String path) {
        return MicrocksResource.address("Training API") + path;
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

    private static RequestSpecification booking() {
        return given().urlEncodingEnabled(false).header("X-PTA-Tenant", Tenancy.FABIEN);
    }

    /** pta-booking tells that the session paid with the order was cancelled in time; done once pta-invoicing dealt with it. */
    void cancelled(String order) {
        var event = new JsonObject().put("id", UUID.randomUUID().toString()).put("type", "PaidBookingCancelled")
                .put("session", slot).put("participant", client).put("payment", order).put("tenant", Tenancy.FABIEN);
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
        placed.forEach(id -> tenants.run(TenantId.of(Tenancy.FABIEN), () -> orders.findOne(UUID.fromString(id))
                .flatMap(o -> orders.save(o.gift(o.gift(), Instant.now().minus(Duration.ofHours(3)))))).await().atMost(Duration.ofSeconds(10)));
        aMinuteLater();
    }
}
