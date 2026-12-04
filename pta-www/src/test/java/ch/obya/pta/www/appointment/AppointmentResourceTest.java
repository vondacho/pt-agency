package ch.obya.pta.www.appointment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.booking.SessionView;
import ch.obya.pta.www.shop.ShoppingClient;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Booking personal training in the coach's free slots: services and slots are public, the booking is the participant's. */
@QuarkusTest
class AppointmentResourceTest {

    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    static final UUID PERSONAL = UUID.randomUUID();
    static final LocalDateTime MONDAY_9 = LocalDate.now().plusDays(10).atTime(9, 0);

    @InjectMock
    @RestClient
    AppointmentClient appointments;

    @InjectMock
    @RestClient
    ShoppingClient shopping;

    @InjectMock
    @RestClient
    ch.obya.pta.www.pay.InvoicingClient invoicing;

    private static ShoppingClient.Article article(UUID id, String name, ShoppingClient.Appointment appointment) {
        return new ShoppingClient.Article(new ShoppingClient.Ref(id), new ShoppingClient.Content(name), new ShoppingClient.Content("-"),
                null, new ShoppingClient.Price(90.0), Set.of(new ShoppingClient.Tag("SESSION")), Set.of(), null, null, appointment);
    }

    @Test
    void the_services_are_the_articles_booked_as_appointments() {
        when(shopping.articles(anyList(), anyBoolean())).thenReturn(Uni.createFrom().item(List.of(
                article(PERSONAL, "Personal training", new ShoppingClient.Appointment(60,
                        List.of(new ShoppingClient.FormatPrice("HOME", 110), new ShoppingClient.FormatPrice("REMOTE", 70)), 1, false)),
                article(UUID.randomUUID(), "Bootcamp", null))));

        given().when().get("/api/appointments/services").then().statusCode(200)
                .body("name", contains("Personal training"),
                        "[0].durationMinutes", equalTo(60),
                        "[0].formats.format", contains("HOME", "REMOTE"));
    }

    @Test
    void a_service_comes_with_the_trial_that_opens_it() {
        var personal = new ShoppingClient.Article(new ShoppingClient.Ref(PERSONAL), new ShoppingClient.Content("Personal training"),
                null, null, new ShoppingClient.Price(90.0), Set.of(new ShoppingClient.Tag("SESSION"), new ShoppingClient.Tag("PERSONAL_TRAINING")),
                Set.of(), null, null, new ShoppingClient.Appointment(60, List.of(new ShoppingClient.FormatPrice("GYM", 90)), 1, false));
        var groupTrial = new ShoppingClient.Article(new ShoppingClient.Ref(UUID.randomUUID()), new ShoppingClient.Content("Trial week"),
                null, null, new ShoppingClient.Price(29.0), Set.of(new ShoppingClient.Tag("SUBSCRIPTION"), new ShoppingClient.Tag("TRIAL")),
                Set.of(new ShoppingClient.Tag("SESSION"), new ShoppingClient.Tag("COURSE")), null, null, null);
        var ptTrial = new ShoppingClient.Article(new ShoppingClient.Ref(UUID.randomUUID()), new ShoppingClient.Content("Personal training trial"),
                null, null, new ShoppingClient.Price(20.0), Set.of(new ShoppingClient.Tag("PASS"), new ShoppingClient.Tag("TRIAL")),
                Set.of(new ShoppingClient.Tag("SESSION"), new ShoppingClient.Tag("PERSONAL_TRAINING")), new ShoppingClient.Quota(0, 1), null, null);
        when(shopping.articles(List.of("SESSION"), true)).thenReturn(Uni.createFrom().item(List.of(personal)));
        when(shopping.articles(List.of("SUBSCRIPTION", "PASS"), true)).thenReturn(Uni.createFrom().item(List.of(groupTrial, ptTrial)));
        given().when().get("/api/appointments/services").then().statusCode(200)
                .body("[0].trial.name", equalTo("Personal training trial"), "[0].trial.price", equalTo(20.0f));
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void a_participant_books_for_themselves() {
        var sent = ArgumentCaptor.forClass(AppointmentClient.NewAppointment.class);
        when(appointments.book(sent.capture())).thenReturn(Uni.createFrom().item(new SessionView(UUID.randomUUID(), "Personal training",
                MONDAY_9.toLocalDate(), LocalTime.of(9, 0), LocalTime.of(10, 0), "Online", 1, 1, 1, 0, 0, true, "DONE", null,
                "REMOTE", 1, "https://meet.jit.si/pta-abc")));

        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"service\":\"%s\",\"format\":\"REMOTE\",\"start\":\"%s\"}".formatted(PERSONAL, MONDAY_9))
                .when().post("/api/me/appointments")
                .then().statusCode(201).body("meetingUrl", equalTo("https://meet.jit.si/pta-abc"));

        assertThat(sent.getValue().participant()).isEqualTo(UUID.fromString(ALICE));
        assertThat(sent.getValue().article()).isEqualTo(PERSONAL);
        assertThat(sent.getValue().people()).isEqualTo(1);
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void a_refusal_is_relayed_with_its_code() {
        when(appointments.book(any())).thenReturn(Uni.createFrom().failure(new WebApplicationException(
                Response.status(409).entity(Map.of("code", "SlotNotFree", "detail", "taken")).build())));

        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"service\":\"%s\",\"format\":\"HOME\",\"start\":\"%s\",\"address\":\"Rua A 1\",\"postcode\":\"1000-001\"}"
                        .formatted(PERSONAL, MONDAY_9))
                .when().post("/api/me/appointments")
                .then().statusCode(409).body("code", equalTo("SlotNotFree"),
                        "detail", equalTo("This slot was just taken: please choose another one."));
    }

    @Test
    void booking_needs_a_linked_participant_and_the_spa_header() {
        given().contentType("application/json").body("{\"service\":\"%s\",\"format\":\"REMOTE\",\"start\":\"%s\"}".formatted(PERSONAL, MONDAY_9))
                .when().post("/api/me/appointments")
                .then().statusCode(401);
        verifyNoInteractions(appointments);
    }

    private static SessionView held(UUID id) {
        return new SessionView(id, "Personal training", MONDAY_9.toLocalDate(), LocalTime.of(9, 0), LocalTime.of(10, 0), "Online",
                1, 1, 0, 1, 0, false, null, null, "REMOTE", 1, "https://meet.jit.si/pta-x");
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void pay_and_book_holds_the_slot_then_opens_the_payment_in_the_participants_language() {
        var session = UUID.randomUUID();
        when(appointments.hold(any())).thenReturn(Uni.createFrom().item(held(session)));
        var sent = ArgumentCaptor.forClass(ch.obya.pta.www.pay.InvoicingClient.NewAppointmentCheckout.class);
        when(invoicing.checkoutAppointment(sent.capture())).thenReturn(Uni.createFrom().item(new ch.obya.pta.www.pay.InvoicingClient.Order(
                UUID.randomUUID(), UUID.fromString(ALICE), PERSONAL, "Personal training", 7000, "eur", MONDAY_9.toLocalDate(),
                "PENDING", "https://checkout.stripe.test/c/pay/cs_1", java.time.Instant.now(), null, null, session)));

        given().header("X-PTA-Request", "1").contentType("application/json").queryParam("language", "pt")
                .body("{\"service\":\"%s\",\"format\":\"REMOTE\",\"start\":\"%s\"}".formatted(PERSONAL, MONDAY_9))
                .when().post("/api/me/appointments/checkout")
                .then().statusCode(201).body("checkoutUrl", equalTo("https://checkout.stripe.test/c/pay/cs_1"));

        assertThat(sent.getValue().session()).isEqualTo(session);
        assertThat(sent.getValue().customer()).isEqualTo(UUID.fromString(ALICE));
        assertThat(sent.getValue().format()).isEqualTo("REMOTE");
        assertThat(sent.getValue().language()).isEqualTo("pt");
        assertThat(sent.getValue().successUrl()).isEqualTo("http://localhost:8081/shop/payment?order={order}");
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = ALICE))
    void the_hold_is_released_when_the_payment_cannot_be_opened() {
        var session = UUID.randomUUID();
        when(appointments.hold(any())).thenReturn(Uni.createFrom().item(held(session)));
        when(appointments.release(any(), any())).thenReturn(Uni.createFrom().voidItem());
        when(invoicing.checkoutAppointment(any())).thenReturn(Uni.createFrom().failure(new jakarta.ws.rs.ProcessingException("down")));

        given().header("X-PTA-Request", "1").contentType("application/json")
                .body("{\"service\":\"%s\",\"format\":\"REMOTE\",\"start\":\"%s\"}".formatted(PERSONAL, MONDAY_9))
                .when().post("/api/me/appointments/checkout")
                .then().statusCode(502);
        org.mockito.Mockito.verify(appointments).release(session, UUID.fromString(ALICE));
    }
}
