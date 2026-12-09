package ch.obya.pta.customer.infrastructure.web;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static ch.obya.pta.customer.Tenancy.FRANCOIS;
import static ch.obya.pta.customer.Tenancy.as;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

/**
 * Requesting, cancelling and confirming subscriptions, through the real service and database (seeded customers),
 * with pta-shopping stubbed by WireMock. Each test uses its own article, so they do not interfere.
 */
@QuarkusTest
@ConnectWireMock
class SubscriptionRequestFlowTest {

    static final String BOB = "20000000-0000-0000-0000-00000000000b";

    WireMock wiremock;

    /** An article of the catalogue, as pta-shopping represents it. */
    private String article(String durationTag, String quota) {
        var id = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + id)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Pass"},"profile":[{"name":"SUBSCRIPTION"}%s],
                 "grants":[{"name":"SESSION"},{"name":"COURSE"}]%s}"""
                .formatted(id, durationTag == null ? "" : ",{\"name\":\"" + durationTag + "\"}",
                        quota == null ? "" : ",\"quota\":" + quota))));
        return id;
    }

    private String request(String article) {
        return as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(article))
                .when().post("/customers/{id}/subscription-requests", BOB)
                .then().statusCode(201)
                .body("status", equalTo("PENDING"), "articleId", equalTo(article))
                .extract().path("id");
    }

    @Test
    void a_confirmed_request_becomes_a_subscription_for_the_article_duration() {
        var monthly = article("ONE_MONTH", null);
        var request = request(monthly);
        var from = LocalDate.now().plusDays(3);

        as(FRANCOIS).queryParam("from", from.toString())
                .when().post("/customers/{id}/subscription-requests/{r}/confirmation", BOB, request)
                .then().statusCode(200)
                .body("status", equalTo("CONFIRMED"));

        as(FRANCOIS).queryParam("at", from.plusDays(10).toString())
                .when().get("/customers/{id}/subscriptions", BOB)
                .then().statusCode(200)
                .body("find { it.articleId.id == '%s' }.validity.from".formatted(monthly), equalTo(from.toString()),
                        "find { it.articleId.id == '%s' }.validity.to".formatted(monthly), equalTo(from.plusMonths(1).minusDays(1).toString()));
    }

    @Test
    void a_pass_includes_its_sessions() {
        var card = article("ONE_YEAR", "{\"min\":0,\"max\":10}");
        var request = request(card);

        as(FRANCOIS).when().post("/customers/{id}/subscription-requests/{r}/confirmation", BOB, request).then().statusCode(200);

        as(FRANCOIS).when().get("/customers/{id}/subscriptions", BOB)
                .then().statusCode(200)
                .body("find { it.articleId.id == '%s' }.credits".formatted(card), equalTo(10));
    }

    @Test
    void requests_are_listed_and_a_pending_one_can_be_cancelled_once() {
        var trial = article("ONE_WEEK", null);
        var request = request(trial);

        as(FRANCOIS).when().get("/customers/{id}/subscription-requests", BOB)
                .then().statusCode(200)
                .body("id", hasItem(request));

        as(FRANCOIS).when().delete("/customers/{id}/subscription-requests/{r}", BOB, request)
                .then().statusCode(200).body("status", equalTo("CANCELLED"));
        as(FRANCOIS).when().delete("/customers/{id}/subscription-requests/{r}", BOB, request)
                .then().statusCode(422).body("code", equalTo("RequestNotPending"));
        as(FRANCOIS).when().post("/customers/{id}/subscription-requests/{r}/confirmation", BOB, request)
                .then().statusCode(422);
        as(FRANCOIS).when().get("/customers/{id}/subscriptions", BOB)
                .then().body("articleId.id", not(hasItem(trial)));
    }

    @Test
    void a_second_pending_request_for_the_same_article_is_a_conflict() {
        var monthly = article("ONE_MONTH", null);
        request(monthly);

        as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(monthly))
                .when().post("/customers/{id}/subscription-requests", BOB)
                .then().statusCode(409).body("code", equalTo("RequestAlreadyPending"));
    }

    @Test
    void an_article_outside_the_catalogue_cannot_be_requested() {
        var unknown = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + unknown)).willReturn(aResponse().withStatus(404)));

        as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(unknown))
                .when().post("/customers/{id}/subscription-requests", BOB)
                .then().statusCode(422).body("code", equalTo("UnknownArticle"));
    }

    @Test
    void an_unavailable_catalogue_answers_502() {
        var article = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + article)).willReturn(aResponse().withStatus(503)));

        as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(article))
                .when().post("/customers/{id}/subscription-requests", BOB)
                .then().statusCode(502).body("code", equalTo("ServiceUnavailable"));
    }

    @Test
    void requests_of_an_unknown_customer_are_not_found() {
        as(FRANCOIS).when().get("/customers/{id}/subscription-requests", UUID.randomUUID())
                .then().statusCode(404);
    }

    @Test
    void the_desk_lists_the_pending_requests_of_every_customer_until_confirmed() {
        var monthly = article("ONE_MONTH", null);
        var request = request(monthly);

        as(FRANCOIS).when().get("/subscription-requests")
                .then().statusCode(200)
                .body("find { it.id == '%s' }.customerId".formatted(request), equalTo(BOB),
                        "find { it.id == '%s' }.lastName".formatted(request), equalTo("Keller"),
                        "find { it.id == '%s' }.status".formatted(request), equalTo("PENDING"));

        as(FRANCOIS).when().post("/customers/{id}/subscription-requests/{r}/confirmation", BOB, request).then().statusCode(200);

        as(FRANCOIS).when().get("/subscription-requests").then().statusCode(200).body("id", not(hasItem(request)));
        as(FRANCOIS).queryParam("status", "CONFIRMED").when().get("/subscription-requests")
                .then().statusCode(200).body("id", hasItem(request));
        as(FRANCOIS).queryParam("status", "LOST").when().get("/subscription-requests").then().statusCode(400);
    }

    @Test
    void a_subscription_bought_online_is_recorded_once_and_checked_beforehand() {
        var monthly = article("ONE_MONTH", null);
        var from = LocalDate.now().plusDays(2);
        var payment = UUID.randomUUID().toString();

        as(FRANCOIS).queryParam("article", monthly).queryParam("from", from.toString())
                .when().get("/customers/{id}/purchases/eligibility", BOB)
                .then().statusCode(200).body("possible", equalTo(true));

        for (int i = 0; i < 2; i++) { // notified twice: recorded once
            as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\",\"from\":\"%s\"}".formatted(monthly, from))
                    .when().put("/customers/{id}/purchases/{payment}", BOB, payment)
                    .then().statusCode(200)
                    .body("status", equalTo("CONFIRMED"), "payment", equalTo(payment));
        }
        as(FRANCOIS).when().get("/customers/{id}/subscription-requests", BOB)
                .then().statusCode(200)
                .body("findAll { it.payment == '%s' }.size()".formatted(payment), equalTo(1));

        as(FRANCOIS).queryParam("article", monthly).queryParam("from", from.plusDays(5).toString())
                .when().get("/customers/{id}/purchases/eligibility", BOB)
                .then().statusCode(200)
                .body("possible", equalTo(false), "heldUntil", equalTo(from.plusMonths(1).minusDays(1).toString()));
        as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\",\"from\":\"%s\"}".formatted(monthly, from.plusDays(5)))
                .when().put("/customers/{id}/purchases/{payment}", BOB, UUID.randomUUID().toString())
                .then().statusCode(409);
    }

    @Test
    void a_pass_pays_for_each_booked_session_once_until_none_is_left() {
        var twoSessions = article("ONE_YEAR", "{\"min\":0,\"max\":2}");
        var request = as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(twoSessions))
                .when().put("/customers/{id}/purchases/{payment}", BOB, UUID.randomUUID().toString())
                .then().statusCode(200).extract().<String>path("subscription");
        var charge = "/customers/{id}/subscriptions/{subscription}/charges/{session}";

        as(FRANCOIS).when().put(charge, BOB, request, "session-1").then().statusCode(204);
        as(FRANCOIS).when().put(charge, BOB, request, "session-1").then().statusCode(204); // retried: paid once
        as(FRANCOIS).when().put(charge, BOB, request, "session-2").then().statusCode(204);
        as(FRANCOIS).when().put(charge, BOB, request, "session-3").then().statusCode(409)
                .body("code", equalTo("SubscriptionWithoutCredit"));
        as(FRANCOIS).queryParam("at", LocalDate.now().toString()).when().get("/customers/{id}/subscriptions", BOB)
                .then().statusCode(200).body("find { it.id.id == '%s' }.credits".formatted(request), equalTo(0));

        as(FRANCOIS).when().delete(charge, BOB, request, "session-1").then().statusCode(204);
        as(FRANCOIS).when().put(charge, BOB, request, "session-3").then().statusCode(204);
    }

    @jakarta.inject.Inject
    @org.eclipse.microprofile.reactive.messaging.spi.Connector(io.smallrye.reactive.messaging.memory.TestingConnector.CONNECTOR)
    io.smallrye.reactive.messaging.memory.TestingConnector connector;

    private int creditsOf(String subscription) {
        return as(FRANCOIS).queryParam("at", LocalDate.now().toString()).when().get("/customers/{id}/subscriptions", BOB)
                .then().statusCode(200).extract().path("find { it.id.id == '%s' }.credits".formatted(subscription));
    }

    /** Waits until the pass has the credits (messages are applied asynchronously). */
    private void creditsBecome(String subscription, int credits) throws InterruptedException {
        for (int i = 0; i < 50 && creditsOf(subscription) != credits; i++) Thread.sleep(100);
        org.assertj.core.api.Assertions.assertThat(creditsOf(subscription)).isEqualTo(credits);
    }

    private io.vertx.core.json.JsonObject event(String type, String session, String subscription) {
        return new io.vertx.core.json.JsonObject()
                .put("id", UUID.randomUUID().toString()).put("type", type).put("occurredAt", java.time.Instant.now().toString())
                .put("session", session).put("participant", BOB).put("subscription", subscription);
    }

    @Test
    void pta_bookings_events_use_and_give_back_the_sessions_of_a_pass_once_each() throws InterruptedException {
        var twoSessions = article("ONE_YEAR", "{\"min\":0,\"max\":2}");
        var pass = as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(twoSessions))
                .when().put("/customers/{id}/purchases/{payment}", BOB, UUID.randomUUID().toString())
                .then().statusCode(200).extract().<String>path("subscription");
        var events = connector.incoming("booking-events");
        var session = UUID.randomUUID().toString();

        events.deliver(event("SubscriptionCharged", session, pass));
        events.deliver(event("SubscriptionCharged", session, pass)); // delivered again: counted once
        creditsBecome(pass, 1);

        events.deliver(event("SessionBooked", session, null)); // not about a pass: ignored
        events.deliver(event("SubscriptionCredited", session, pass));
        creditsBecome(pass, 2);
    }

    @Test
    void a_booking_event_applies_in_the_business_it_names_only() throws InterruptedException {
        var twoSessions = article("ONE_YEAR", "{\"min\":0,\"max\":2}");
        var pass = as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(twoSessions))
                .when().put("/customers/{id}/purchases/{payment}", BOB, UUID.randomUUID().toString())
                .then().statusCode(200).extract().<String>path("subscription");
        var events = connector.incoming("booking-events");

        // Bob and his pass are not Luisa's: an event of her business leaves them unchanged
        events.deliver(event("SubscriptionCharged", UUID.randomUUID().toString(), pass).put("tenant", "luisa-castaneda"));
        events.deliver(event("SubscriptionCharged", UUID.randomUUID().toString(), pass).put("tenant", FRANCOIS));
        creditsBecome(pass, 1);
        Thread.sleep(300);
        org.assertj.core.api.Assertions.assertThat(creditsOf(pass)).isEqualTo(1);
    }
}
