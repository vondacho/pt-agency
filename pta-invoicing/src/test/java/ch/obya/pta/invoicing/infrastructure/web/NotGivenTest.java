package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.invoicing.application.CheckoutService;
import ch.obya.pta.invoicing.application.OrderRepository;
import ch.obya.pta.invoicing.domain.Order;
import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.LUISA;
import static ch.obya.pta.invoicing.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Paid orders whose purchase cannot be given, or not yet, or was given with another: refunded, or tried again. */
@QuarkusTest
@ConnectWireMock
class NotGivenTest {

    WireMock wiremock;

    @Inject
    CheckoutService service;
    @Inject
    OrderRepository orders;
    @Inject
    Tenants tenants;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        wiremock.register(get(urlPathMatching("/v1/checkout/sessions/.*")).willReturn(okJson("""
                {"id":"cs","status":"complete","payment_status":"paid","payment_intent":"pi"}""")));
        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(okJson("{\"id\":\"re_1\",\"status\":\"succeeded\"}")));
        wiremock.register(post(urlPathMatching("/packs/.*/sold")).willReturn(okJson("{}")));
        wiremock.register(post(urlPathEqualTo("/licences")).willReturn(okJson("{}")));
    }

    /** An order whose checkout is open, as the service leaves it. */
    private Order open(Order order) {
        order.checkout("cs_" + order.id(), "https://checkout.stripe.test/c/pay/p");
        return stored(order);
    }

    private Order stored(Order order) {
        return tenants.run(TenantId.of(FRANCOIS), () -> orders.save(order)).await().atMost(Duration.ofSeconds(10));
    }

    private Order now(Order order) {
        return tenants.run(TenantId.of(FRANCOIS), () -> orders.findOne(order.id())).await().atMost(Duration.ofSeconds(10));
    }

    private void retry() {
        try {
            VertxContextSupport.subscribeAndAwait(() -> service.retryActivations());
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private static void paid(Order order) {
        var payload = """
                {"id":"evt_%s","type":"checkout.session.completed","data":{"object":{"id":"cs_%s","payment_status":"paid"}}}"""
                .formatted(UUID.randomUUID(), order.id());
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign("whsec_test_dummy", now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);
    }

    private static Order pass() {
        return Order.open(UUID.randomUUID(), UUID.randomUUID(), "Card", 1000, "chf", LocalDate.now());
    }

    /** The same digital product, pack, or pack bought by a business, twice. */
    private List<Order> twice(int kind) {
        var customer = UUID.randomUUID();
        var article = UUID.randomUUID();
        var buyer = "buyer-" + customer;
        return java.util.stream.Stream.generate(() -> open(switch (kind) {
            case 0 -> Order.open(customer, article, "Video", 1000, "chf", LocalDate.now()).digital(true);
            case 1 -> Order.open(customer, article, "Pack", 1000, "chf", LocalDate.now()).pack(article);
            case 2 -> Order.forBusiness(buyer, article, "Video", 1000, "chf", true);
            default -> Order.forLicence(buyer, article, "Pack", 1000, "chf");
        })).limit(2).toList();
    }

    private static void both(List<Order> two, Consumer<Order> what) {
        CompletableFuture.allOf(two.stream().map(o -> CompletableFuture.runAsync(() -> what.accept(o))).toArray(CompletableFuture[]::new)).join();
    }

    @RepeatedTest(40)
    void bought_for_good_and_paid_twice_at_once_one_is_refunded(org.junit.jupiter.api.RepetitionInfo repetition) {
        var two = twice(repetition.getCurrentRepetition() % 4);
        both(two, NotGivenTest::paid);
        retry(); // one may have been told only then that it is the one refunded
        assertThat(two.stream().map(o -> now(o).status())).containsExactlyInAnyOrder(Order.Status.ACTIVATED, Order.Status.REFUNDED);
    }

    @Test
    void the_payment_received_last_is_refunded() {
        for (int kind = 0; kind < 4; kind++) {
            var two = twice(kind);
            paid(two.get(1));
            paid(two.get(0));
            assertThat(now(two.get(1)).status()).isEqualTo(Order.Status.ACTIVATED);
            assertThat(now(two.get(0)).status()).isEqualTo(Order.Status.REFUNDED);
        }
    }

    @Test
    void the_order_paid_first_has_the_other_refunded_before_it_is_given() {
        var two = twice(1);
        two.forEach(o -> {
            var paid = now(o);
            paid.paid();
            stored(paid); // both received, neither given yet
        });
        paid(two.getFirst());
        assertThat(now(two.getFirst()).status()).isEqualTo(Order.Status.ACTIVATED);
        assertThat(now(two.getLast()).awaitsRefund()).isTrue();
        wiremock.verifyThat(1, postRequestedFor(urlPathMatching("/packs/.*/sold")));
        retry();
        assertThat(now(two.getLast()).status()).isEqualTo(Order.Status.REFUNDED);
    }

    @Test
    void the_second_payment_is_refunded_even_while_the_first_waits() {
        wiremock.register(post(urlPathMatching("/packs/.*/sold")).willReturn(aResponse().withStatus(503)));
        var two = twice(1);
        two.forEach(NotGivenTest::paid);
        assertThat(two.stream().map(o -> now(o).status())).containsExactly(Order.Status.PAID, Order.Status.REFUNDED);
        wiremock.register(post(urlPathMatching("/packs/.*/sold")).willReturn(okJson("{}")));
        retry();
        assertThat(now(two.getFirst()).status()).isEqualTo(Order.Status.ACTIVATED);
    }

    @Test
    void a_product_or_a_programme_may_be_bought_again() {
        var customer = UUID.randomUUID();
        var article = UUID.randomUUID();
        wiremock.register(post(urlPathMatching("/programs/.*/sold")).willReturn(okJson("{}")));
        for (int i = 0; i < 2; i++) {
            var product = open(Order.open(customer, article, "Bottle", 1000, "chf", LocalDate.now()).product(true, null));
            var program = open(Order.open(customer, article, "Programme", 1000, "chf", LocalDate.now()).program(article));
            paid(product);
            paid(program);
            assertThat(now(product).status()).isEqualTo(Order.Status.ACTIVATED);
            assertThat(now(program).status()).isEqualTo(Order.Status.ACTIVATED);
        }
        // nor by another client
        var other = open(Order.open(UUID.randomUUID(), article, "Video", 1000, "chf", LocalDate.now()).digital(true));
        paid(other);
        assertThat(now(other).status()).isEqualTo(Order.Status.ACTIVATED);
    }

    @ParameterizedTest
    @CsvSource({"404,NoCustomer,REFUNDED", "409,SubscriptionOverlapsExisting,REFUNDED", "422,UnknownArticle,REFUNDED",
            "409,ConcurrentModification,PAID", "400,AttributeNotNull,PAID", "401,,PAID", "415,,PAID", "429,,PAID", "500,,PAID", "503,,PAID"})
    void only_a_refusal_is_refunded(int status, String code, Order.Status expected) {
        wiremock.register(put(urlPathMatching("/customers/.*/purchases/.*")).willReturn(aResponse().withStatus(status)
                .withHeader("Content-Type", "application/problem+json").withBody(code == null ? "" : "{\"code\":\"%s\"}".formatted(code))));
        var order = open(pass());
        paid(order);
        var after = now(order);
        assertThat(after.status()).isEqualTo(expected);
        assertThat(after.awaitsActivation()).isEqualTo(expected == Order.Status.PAID);
        assertThat(after.lastError()).contains("pta-customer " + status).contains(code == null ? "" : code);
        wiremock.verifyThat(expected == Order.Status.PAID ? 0 : 1, postRequestedFor(urlPathEqualTo("/v1/refunds")));
    }

    @Test
    void a_refund_is_asked_with_another_key_each_time_and_one_made_already_is_enough() {
        wiremock.register(put(urlPathMatching("/customers/.*/purchases/.*")).willReturn(aResponse().withStatus(409)));
        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(aResponse().withStatus(500)));
        var order = open(pass());
        paid(order);
        assertThat(now(order).awaitsRefund()).isTrue();
        as(FRANCOIS).when().get("/orders/{id}", order.id()).then().statusCode(200).body("refunding", org.hamcrest.Matchers.is(true));

        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"code\":\"balance_insufficient\"}}")));
        retry();
        assertThat(now(order).awaitsRefund()).isTrue();

        wiremock.register(post(urlPathEqualTo("/v1/refunds")).willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"code\":\"charge_already_refunded\"}}")));
        retry();
        assertThat(now(order).status()).isEqualTo(Order.Status.REFUNDED);
        for (var key : List.of("refund-" + order.id(), "refund-" + order.id() + "-1", "refund-" + order.id() + "-2")) {
            wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/refunds")).withHeader("Idempotency-Key", equalTo(key)));
        }
        // refused once: never asked to pta-customer again
        wiremock.verifyThat(1, putRequestedFor(urlPathMatching("/customers/.*/purchases/.*")));
        paid(order); // Stripe tells it once more
        assertThat(now(order).status()).isEqualTo(Order.Status.REFUNDED);
    }

    @Test
    void a_session_is_not_booked_once_its_day_is_over() {
        wiremock.register(post(urlPathMatching("/appointments/.*/confirm")).willReturn(okJson("{}")));
        var over = open(Order.forAppointment(UUID.randomUUID(), UUID.randomUUID(), "Personal training", 1000, "chf",
                LocalDate.now().minusDays(1), UUID.randomUUID(), "REMOTE"));
        paid(over);
        assertThat(now(over).status()).isEqualTo(Order.Status.REFUNDED);
        wiremock.verifyThat(0, postRequestedFor(urlPathMatching("/appointments/.*/confirm")));
    }

    @Test
    void what_was_given_up_before_stays_as_it_is() {
        wiremock.register(put(urlPathMatching("/customers/.*/purchases/.*")).willReturn(okJson("{}")));
        var order = pass();
        order.checkout("cs_" + order.id(), "https://checkout.stripe.test/c/pay/p");
        order.paid();
        stored(order.waiting(false, true));
        retry();
        paid(order);
        assertThat(now(order).status()).isEqualTo(Order.Status.PAID);
        wiremock.verifyThat(0, putRequestedFor(urlPathMatching("/customers/.*/purchases/.*")));
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/v1/refunds")));
        as(LUISA).when().get("/orders/{id}", order.id()).then().statusCode(404);
    }
}
