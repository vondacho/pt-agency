package ch.obya.pta.www.pay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;
import io.smallrye.mutiny.Uni;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Paying online for the signed-in participant: identified by the token, sent back to the shop. */
@QuarkusTest
class PaymentResourceTest {

    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    static final UUID MONTHLY = UUID.randomUUID();

    @InjectMock
    @RestClient
    InvoicingClient invoicing;

    @Inject
    OnlinePayment onlinePayment;

    @BeforeEach
    void reset() {
        onlinePayment.forget();
    }

    private static InvoicingClient.Order order(UUID id, String status) {
        return new InvoicingClient.Order(id, UUID.fromString(ALICE), MONTHLY, "Monthly group pass", 13900, "chf",
                LocalDate.now(), status, "PENDING".equals(status) ? "https://checkout.stripe.test/c/pay/cs_1" : null,
                Instant.now(), "PENDING".equals(status) ? null : Instant.now(), null, null);
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void a_participant_pays_for_themselves_and_comes_back_to_the_shop() {
        var id = UUID.randomUUID();
        var request = ArgumentCaptor.forClass(InvoicingClient.NewCheckout.class);
        when(invoicing.checkout(request.capture())).thenReturn(Uni.createFrom().item(order(id, "PENDING")));
        var start = LocalDate.now().plusDays(2);

        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"articleId\":\"%s\",\"startDate\":\"%s\",\"language\":\"pt\"}".formatted(MONTHLY, start))
                .when().post("/api/me/payments")
                .then().statusCode(201)
                .body("id", equalTo(id.toString()), "checkoutUrl", equalTo("https://checkout.stripe.test/c/pay/cs_1"));

        var sent = request.getValue();
        assertThat(sent.customer()).isEqualTo(UUID.fromString(ALICE));
        assertThat(sent.article()).isEqualTo(MONTHLY);
        assertThat(sent.startDate()).isEqualTo(start);
        assertThat(sent.successUrl()).isEqualTo("http://localhost:8081/shop/payment?order={order}");
        assertThat(sent.cancelUrl()).isEqualTo("http://localhost:8081/shop?payment=cancelled");
        assertThat(sent.language()).isEqualTo("pt");
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void paying_needs_the_request_header() {
        given().contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(MONTHLY))
                .when().post("/api/me/payments").then().statusCode(403);
        verify(invoicing, never()).checkout(any());
    }

    @Test
    void visitors_cannot_pay() {
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(MONTHLY))
                .when().post("/api/me/payments").then().statusCode(401);
        verify(invoicing, never()).checkout(any());
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void refusals_are_explained() {
        var held = Response.status(409).type("application/problem+json")
                .entity(Map.of("detail", "You already hold Monthly group pass until 23 Dec 2026: choose a start after that day.")).build();
        when(invoicing.checkout(any())).thenReturn(Uni.createFrom().failure(new WebApplicationException(held)));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(MONTHLY))
                .when().post("/api/me/payments")
                .then().statusCode(409)
                .body("detail", equalTo("You already hold Monthly group pass until 23 Dec 2026: choose a start after that day."));

        when(invoicing.checkout(any())).thenReturn(Uni.createFrom().failure(new WebApplicationException(503)));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(MONTHLY))
                .when().post("/api/me/payments")
                .then().statusCode(502)
                .body("detail", equalTo("Online payment is temporarily unavailable. You can still request it."));
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void a_participant_follows_their_payment_and_lists_the_settled_ones() {
        var paid = UUID.randomUUID();
        when(invoicing.order(paid, UUID.fromString(ALICE))).thenReturn(Uni.createFrom().item(order(paid, "ACTIVATED")));
        given().when().get("/api/me/payments/{id}", paid)
                .then().statusCode(200)
                .body("status", equalTo("ACTIVATED"), "name", equalTo("Monthly group pass"), "amount", equalTo(13900));

        var unknown = UUID.randomUUID();
        when(invoicing.order(unknown, UUID.fromString(ALICE))).thenReturn(Uni.createFrom().failure(new WebApplicationException(404)));
        given().when().get("/api/me/payments/{id}", unknown).then().statusCode(404);

        when(invoicing.orders(UUID.fromString(ALICE))).thenReturn(Uni.createFrom().item(List.of(
                order(paid, "ACTIVATED"), order(UUID.randomUUID(), "EXPIRED"), order(UUID.randomUUID(), "PENDING"))));
        given().when().get("/api/me/payments")
                .then().statusCode(200)
                .body("status", contains("ACTIVATED"));
    }

    @Test
    void the_shop_learns_whether_it_can_take_payments_online() {
        when(invoicing.availability()).thenReturn(Uni.createFrom().item(new InvoicingClient.Availability(true)));
        given().when().get("/api/catalogue/payment").then().statusCode(200).body("online", equalTo(true));

        onlinePayment.forget();
        when(invoicing.availability()).thenReturn(Uni.createFrom().failure(new ProcessingException("Connection refused")));
        given().when().get("/api/catalogue/payment").then().statusCode(200).body("online", equalTo(false));
    }
}
