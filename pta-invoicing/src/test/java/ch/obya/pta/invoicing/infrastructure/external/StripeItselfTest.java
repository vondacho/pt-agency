package ch.obya.pta.invoicing.infrastructure.external;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.inject.Inject;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.vertx.VertxContextSupport;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.PaymentGateway;
import ch.obya.pta.invoicing.domain.Order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stripe itself, in its test mode: that it still answers our gateway as it does when it is played, everywhere else.
 * Left out of the build; {@code STRIPE_TEST_SECRET_KEY=sk_test_... mvn test -Dgroups=stripe}, and each night on GitHub.
 * Paying on Stripe's page stays unchecked: Stripe does not let a test drive it.
 */
@Tag("stripe")
@QuarkusTest
@TestProfile(StripeItselfTest.TestMode.class)
class StripeItselfTest {

    private static final String STRIPE = "https://api.stripe.com";

    public static class TestMode implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.rest-client.stripe.url", STRIPE, "pta.stripe.secret-key", key());
        }
    }

    /** Never a live key: these tests charge cards. */
    private static String key() {
        var key = Optional.ofNullable(System.getenv("STRIPE_TEST_SECRET_KEY")).orElse("");
        if (!key.startsWith("sk_test_") && !key.startsWith("rk_test_")) {
            throw new IllegalStateException("STRIPE_TEST_SECRET_KEY must be a key of Stripe's test mode: sk_test_... or rk_test_...");
        }
        return key;
    }

    @Inject
    StripeGateway gateway;

    @RestClient
    StripeGateway.StripeRefunds refunds;

    @Inject
    ObjectMapper json;

    @Test
    void a_checkout_is_opened_and_read_back_unpaid() throws Throwable {
        var checkout = await(gateway.createCheckout(order(), "nina@example.com", "en", "10 sessions",
                "https://example.com/paid", "https://example.com/shop", Instant.now().plus(Duration.ofHours(1))));

        assertTrue(checkout.session().startsWith("cs_test_"), checkout.session());
        assertTrue(checkout.url().startsWith("https://"), checkout.url());
        assertEquals(PaymentGateway.Outcome.OPEN, await(gateway.outcomeOf(checkout.session(), null)));
    }

    @Test
    void a_payment_is_refunded_once_even_when_asked_again() throws Throwable {
        var order = order();
        order.checkout("cs_test_paid", "https://example.com");
        order.paid();
        var payment = call("POST", "/v1/payment_intents", "amount=" + order.amount() + "&currency=" + order.currency()
                + "&payment_method=pm_card_visa&confirm=true"
                + "&automatic_payment_methods[enabled]=true&automatic_payment_methods[allow_redirects]=never");
        assertEquals("succeeded", payment.path("status").asText());
        var intent = payment.path("id").asText();
        var paid = gatewayWhoseSessionsArePaidBy(intent);

        order.toRefund("the session was cancelled");
        await(paid.refund(order)); // asked,
        await(paid.refund(order)); // asked again with the same key,
        order.refundFailed();
        await(paid.refund(order)); // and with another: Stripe says that it is refunded already

        var given = call("GET", "/v1/refunds?payment_intent=" + intent, null).path("data");
        assertEquals(1, given.size());
        assertEquals(order.amount(), given.get(0).path("amount").asLong());
    }

    /** Only Stripe's page pays a checkout: here its payment is one made with a test card. The refunds are Stripe's. */
    private StripeGateway gatewayWhoseSessionsArePaidBy(String intent) {
        var paid = new StripeGateway();
        paid.secretKey = Optional.of(key());
        paid.refunds = refunds;
        paid.api = new StripeGateway.StripeApi() {
            @Override
            public Uni<StripeGateway.Session> create(String authorization, String idempotencyKey, String account, String form) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Uni<StripeGateway.Session> get(String authorization, String account, String id) {
                return Uni.createFrom().item(new StripeGateway.Session(id, null, "complete", "paid", null, intent));
            }
        };
        return paid;
    }

    private static Order order() {
        return Order.open(UUID.randomUUID(), UUID.randomUUID(), "10-session group card", 22000, "chf", LocalDate.now());
    }

    private JsonNode call(String method, String path, String form) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(STRIPE + path)).header("Authorization", "Bearer " + key())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .method(method, form == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(form)).build();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), response.body());
            return json.readTree(response.body());
        }
    }

    private static <T> T await(Uni<T> uni) throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> uni);
    }
}
