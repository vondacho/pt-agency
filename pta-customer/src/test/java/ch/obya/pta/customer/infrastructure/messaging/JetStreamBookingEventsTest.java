package ch.obya.pta.customer.infrastructure.messaging;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.reactive.messaging.nats.jetstream.client.Client;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.Message;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.Metadata;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.PublishHeaders;
import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.common.annotation.Identifier;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static ch.obya.pta.customer.Tenancy.FRANCOIS;
import static ch.obya.pta.customer.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-booking's events through a real JetStream (the NATS Dev Service) and the durable consumer pta-customer: a
 * session charged to a pass once, though pta-booking's outbox sent its message twice (the same Nats-Msg-Id).
 */
@QuarkusTest
@ConnectWireMock
@TestProfile(JetStreamBookingEventsTest.OnJetStream.class)
class JetStreamBookingEventsTest {

    /** The channel on JetStream rather than on the testing connector. */
    public static class OnJetStream implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("mp.messaging.incoming.booking-events.connector", "quarkus-jetstream");
        }
    }

    static final String BOB = "20000000-0000-0000-0000-00000000000b";

    WireMock wiremock;

    @Inject
    @Identifier("default")
    Client client;

    @Test
    void a_session_sent_twice_by_pta_booking_is_charged_once() throws InterruptedException {
        var pass = passOfTwoSessions();
        var event = new LinkedHashMap<String, Object>();
        event.put("id", UUID.randomUUID().toString());
        event.put("type", "SubscriptionCharged");
        event.put("occurredAt", Instant.now().toString());
        event.put("session", UUID.randomUUID().toString());
        event.put("participant", BOB);
        event.put("subscription", pass);
        event.put("tenant", FRANCOIS);

        publish(event);
        publish(event); // the outbox sending it again: JetStream stores it once
        creditsBecome(pass, 1);
        Thread.sleep(500);
        assertThat(creditsOf(pass)).isEqualTo(1);
    }

    /** As pta-booking does: subject pta.booking.<type>, Nats-Msg-Id the event's id. */
    private void publish(Map<String, Object> event) {
        client.publish(Message.of(event, Metadata.of(PublishHeaders.of((String) event.get("id")))),
                "PTA_BOOKING", "pta.booking." + event.get("type")).await().indefinitely();
    }

    private String passOfTwoSessions() {
        var article = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + article)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Pass"},"profile":[{"name":"SUBSCRIPTION"},{"name":"ONE_YEAR"}],
                 "grants":[{"name":"SESSION"},{"name":"COURSE"}],"quota":{"min":0,"max":2}}""".formatted(article))));
        return as(FRANCOIS).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(article))
                .when().put("/customers/{id}/purchases/{payment}", BOB, UUID.randomUUID().toString())
                .then().statusCode(200).extract().path("subscription");
    }

    private int creditsOf(String subscription) {
        return as(FRANCOIS).queryParam("at", LocalDate.now().toString()).when().get("/customers/{id}/subscriptions", BOB)
                .then().statusCode(200).extract().path("find { it.id.id == '%s' }.credits".formatted(subscription));
    }

    /** Waits until the pass has the credits (messages are applied asynchronously). */
    private void creditsBecome(String subscription, int credits) throws InterruptedException {
        for (int i = 0; i < 100 && creditsOf(subscription) != credits; i++) Thread.sleep(100);
        assertThat(creditsOf(subscription)).isEqualTo(credits);
    }
}
