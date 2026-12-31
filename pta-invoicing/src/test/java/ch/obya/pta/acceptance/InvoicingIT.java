package ch.obya.pta.acceptance;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.specification.RequestSpecification;

import io.vertx.core.json.JsonObject;

import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

/**
 * pta-invoicing as it is deployed: articles paid through Stripe, by clients and by other businesses, given to them, and
 * refunded when pta-booking says so on NATS. Stripe and the other services are played by Microcks.
 */
@QuarkusIntegrationTest
@TestProfile(AsDeployed.class)
@QuarkusTestResource(value = MicrocksResource.class, restrictToAnnotatedClass = true)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class InvoicingIT {

    DevServicesContext services;

    private static final String FABIEN = "fabien-gerard";
    private static final String LUCIA = "lucia-nunez";

    private final String client = UUID.randomUUID().toString();

    private static RequestSpecification shop(String business) {
        return AsDeployed.calledBy("pta-customers-portal", business).contentType("application/json");
    }

    private static String goToPay(String business, String checkout, Map<String, String> what) {
        var body = new HashMap<>(what);
        body.put("successUrl", "http://shop.test/payment?order={order}");
        body.put("cancelUrl", "http://shop.test/shop");
        return shop(business).body(body).post(checkout).then().statusCode(201).extract().path("id");
    }

    /** By card on Stripe's page; Stripe then tells pta-invoicing. */
    private static void pay(String order) {
        given().urlEncodingEnabled(false).queryParam("by", "card").post(MicrocksResource.address("Stripe API") + "/c/pay/cs_" + order).then().statusCode(204);
        stripeTells("""
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"cs_%2$s","payment_status":"paid","client_reference_id":"%2$s"}}}"""
                .formatted(UUID.randomUUID(), order));
    }

    private static void stripeTells(String payload) {
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(AsDeployed.WEBHOOK_SECRET, now + "." + payload)))
                .body(payload).post("/webhooks/stripe").then().statusCode(200);
    }

    private static void isStatus(String business, String buyer, String who, String order, String status) {
        shop(business).queryParam(buyer, who).get("/orders/{id}", order).then().statusCode(200).body("status", equalTo(status));
    }

    @Test
    @Order(1)
    void a_client_pays_for_a_card_and_has_it() {
        var order = goToPay(FABIEN, "/checkouts", Map.of("customer", client, "article", World.CARD));
        isStatus(FABIEN, "customer", client, order, "PENDING");
        pay(order);
        isStatus(FABIEN, "customer", client, order, "ACTIVATED");
        AsDeployed.calledBy("pta-backoffice-portal", FABIEN).get("/payments").then().statusCode(200).body("id", hasItem(order));
    }

    @Test
    @Order(2)
    void a_training_cancelled_in_time_is_refunded() {
        var slot = UUID.randomUUID().toString();
        var order = goToPay(FABIEN, "/checkouts/appointments", Map.of("customer", client, "article", World.PERSONAL_TRAINING, "format", "REMOTE",
                "session", slot, "day", LocalDate.now().plusDays(7).toString()));
        pay(order);
        isStatus(FABIEN, "customer", client, order, "ACTIVATED");

        BookingStream.says(services, new JsonObject().put("id", UUID.randomUUID().toString()).put("type", "PaidBookingCancelled")
                .put("session", slot).put("participant", client).put("payment", order).put("tenant", FABIEN));
        AsDeployed.soon(() -> isStatus(FABIEN, "customer", client, order, "REFUNDED"));
    }

    @Test
    @Order(3)
    void a_business_takes_payments_on_its_own_account_from_another_business() {
        AsDeployed.calledBy("pta-backoffice-portal", LUCIA).contentType("application/json")
                .body(Map.of("email", "lucia@example.ch", "country", "CH", "returnUrl", "http://office.test/payments", "refreshUrl", "http://office.test/payments"))
                .post("/payments/account/onboarding").then().statusCode(200);
        shop(LUCIA).get("/checkouts/availability").then().statusCode(200).body("available", equalTo(false));
        stripeTells("""
                {"id":"evt_%s","type":"account.updated","account":"%2$s","data":{"object":{"id":"%2$s","charges_enabled":true,"details_submitted":true,"payouts_enabled":true}}}"""
                .formatted(UUID.randomUUID(), World.LUCIAS_ACCOUNT));
        shop(LUCIA).get("/checkouts/availability").then().statusCode(200).body("available", equalTo(true));

        var buyer = "studio-nord";
        var bottle = goToPay(LUCIA, "/checkouts/businesses", Map.of("buyer", buyer, "article", World.BOTTLE));
        var pack = goToPay(LUCIA, "/checkouts/licences", Map.of("buyer", buyer, "pack", World.LUCIAS_PACK));
        for (var order : List.of(bottle, pack)) pay(order);
        isStatus(LUCIA, "buyer", buyer, pack, "ACTIVATED");
        AsDeployed.calledBy("pta-backoffice-portal", buyer).get("/purchases").then().statusCode(200).body("order.id", hasItem(bottle));
        AsDeployed.calledBy("pta-admin-portal").get("/platform/fees").then().statusCode(200);
    }

    @Test
    @Order(4)
    void a_notification_stripe_did_not_sign_is_refused() {
        assertThat(given().contentType("application/json").header("Stripe-Signature", "t=1,v1=00").body("{}").post("/webhooks/stripe").statusCode())
                .isEqualTo(400);
    }

    /** Last: what the others wrote. */
    @Test
    @Order(Integer.MAX_VALUE)
    void every_kind_of_thing_kept_was_written() {
        AsDeployed.everyTableWasWritten(services);
    }
}
