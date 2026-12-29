package ch.obya.pta.customer.infrastructure.messaging;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.nats.client.api.ConsumerConfiguration;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.Client;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.Message;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.Metadata;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.PublishHeaders;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.common.annotation.Identifier;

import ch.obya.pta.acceptance.MicrocksResource;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.NewsRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.EmailAddress;

import static ch.obya.pta.customer.Articles.TWO_SESSIONS;
import static ch.obya.pta.customer.Tenancy.FABIEN;
import static ch.obya.pta.customer.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-booking's events through a real JetStream (the NATS Dev Service) and the durable consumer pta-customer: a
 * session charged to a pass once, though pta-booking's outbox sent its message twice (the same Nats-Msg-Id).
 */
@QuarkusTest
@QuarkusTestResource(MicrocksResource.class)
@TestProfile(JetStreamBookingEventsTest.OnJetStream.class)
class JetStreamBookingEventsTest {

    /** The channel on JetStream rather than on the testing connector. */
    public static class OnJetStream implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("mp.messaging.incoming.booking-events.connector", "quarkus-jetstream",
                    "mp.messaging.incoming.client-news.connector", "quarkus-jetstream");
        }
    }

    @Inject
    CustomerRepository customers;
    @Inject
    Tenants tenants;

    /** A client of the test's own: the articles are shared. */
    String bob;

    @BeforeEach
    void bob() {
        var customer = Samples.oneCustomer.get();
        customer.modify().reconnect(new EmailAddress("bob.%d@example.test".formatted(System.nanoTime())), null).done();
        tenants.run(TenantId.of(FABIEN), () -> customers.save(customer)).await().atMost(Duration.ofSeconds(10));
        bob = customer.id().id().toString();
    }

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
        event.put("participant", bob);
        event.put("subscription", pass);
        event.put("tenant", FABIEN);

        publish(event);
        publish(event); // the outbox sending it again: JetStream stores it once
        creditsBecome(pass, 1);
        Thread.sleep(500);
        assertThat(creditsOf(pass)).isEqualTo(1);
    }

    @Inject
    Redelivery redelivery;

    /** Created before 2026-12-29, to give a message 5 times. */
    @Test
    void a_consumer_that_gave_up_no_longer_does_and_goes_on_where_it_stood() throws Exception {
        var consumers = client.nativeConnection().jetStreamManagement();
        var before = consumers.getConsumerInfo("PTA_BOOKING", "pta-customer");
        assertThat(before.getConsumerConfiguration().getMaxDeliver()).isEqualTo(-1);
        consumers.addOrUpdateConsumer("PTA_BOOKING",
                ConsumerConfiguration.builder(before.getConsumerConfiguration()).maxDeliver(5).build());
        assertThat(consumers.getConsumerInfo("PTA_BOOKING", "pta-customer").getConsumerConfiguration().getMaxDeliver()).isEqualTo(5);

        redelivery.unlimited();

        var after = consumers.getConsumerInfo("PTA_BOOKING", "pta-customer");
        assertThat(after.getConsumerConfiguration().getMaxDeliver()).isEqualTo(-1);
        assertThat(after.getConsumerConfiguration().getFilterSubjects())
                .containsExactlyInAnyOrder("pta.booking.SubscriptionCharged", "pta.booking.SubscriptionCredited");
        assertThat(after.getDelivered().getStreamSequence()).isGreaterThanOrEqualTo(before.getDelivered().getStreamSequence());

        // and it listens
        a_session_sent_twice_by_pta_booking_is_charged_once();
    }

    @Inject
    NewsRepository news;

    /** On a consumer of its own: the other one's subjects stay as they were. */
    @Test
    void news_of_a_session_reaches_its_client_once() throws Exception {
        var id = UUID.randomUUID();
        var event = new LinkedHashMap<String, Object>();
        event.put("id", id.toString());
        event.put("type", "ClientNews");
        event.put("occurredAt", Instant.now().toString());
        event.put("tenant", FABIEN);
        event.put("participant", bob);
        event.put("news", "CANCELLED");
        event.put("sessions", List.of(Map.of("id", UUID.randomUUID().toString(), "title", "Bootcamp", "start", "2030-01-07T18:30:00",
                "stop", "2030-01-07T19:30:00", "place", "Parc de Milan", "status", "WAITING", "paid", "NOTHING")));

        publish(event);
        News kept = null;
        for (int i = 0; i < 100 && kept == null; i++) {
            Thread.sleep(100);
            kept = tenants.run(TenantId.of(FABIEN), () -> news.findOne(id)).await().atMost(Duration.ofSeconds(10));
        }
        assertThat(kept).isNotNull();
        assertThat(kept.kind()).isEqualTo(News.Kind.CANCELLED);
        var consumers = client.nativeConnection().jetStreamManagement();
        assertThat(consumers.getConsumerInfo("PTA_BOOKING", "pta-customer-news").getConsumerConfiguration().getMaxDeliver()).isEqualTo(-1);
        assertThat(consumers.getConsumerInfo("PTA_BOOKING", "pta-customer").getConsumerConfiguration().getFilterSubjects())
                .doesNotContain("pta.booking.ClientNews");
    }

    /** As pta-booking does: subject pta.booking.<type>, Nats-Msg-Id the event's id. */
    private void publish(Map<String, Object> event) {
        client.publish(Message.of(event, Metadata.of(PublishHeaders.of((String) event.get("id")))),
                "PTA_BOOKING", "pta.booking." + event.get("type")).await().indefinitely();
    }

    private String passOfTwoSessions() {
        return as(FABIEN).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(TWO_SESSIONS))
                .when().put("/customers/{id}/purchases/{payment}", bob, UUID.randomUUID().toString())
                .then().statusCode(200).extract().path("subscription");
    }

    private int creditsOf(String subscription) {
        return as(FABIEN).queryParam("at", LocalDate.now().toString()).when().get("/customers/{id}/subscriptions", bob)
                .then().statusCode(200).extract().path("find { it.id.id == '%s' }.credits".formatted(subscription));
    }

    /** Waits until the pass has the credits (messages are applied asynchronously). */
    private void creditsBecome(String subscription, int credits) throws InterruptedException {
        for (int i = 0; i < 100 && creditsOf(subscription) != credits; i++) Thread.sleep(100);
        assertThat(creditsOf(subscription)).isEqualTo(credits);
    }
}
