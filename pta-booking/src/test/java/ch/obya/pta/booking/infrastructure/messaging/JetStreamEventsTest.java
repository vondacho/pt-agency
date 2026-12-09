package ch.obya.pta.booking.infrastructure.messaging;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkiverse.reactive.messaging.nats.jetstream.client.Client;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.common.annotation.Identifier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-booking's events on a real JetStream (the NATS Dev Service): stored on the stream PTA_BOOKING, and a message sent
 * again with the same id (an outbox resend) stored once.
 */
@QuarkusTest
@TestProfile(JetStreamEventsTest.OnJetStream.class)
class JetStreamEventsTest {

    /** The channel on JetStream rather than on the testing connector. */
    public static class OnJetStream implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("mp.messaging.outgoing.booking-events.connector", "quarkus-jetstream");
        }
    }

    @Inject
    NatsEventPublisher publisher;

    @Inject
    @Identifier("default")
    Client client;

    @Test
    void a_message_sent_twice_is_stored_once() {
        var message = new BookingEventMessage(UUID.randomUUID(), "SubscriptionCharged", Instant.now(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID()).in("francois-marques");
        var before = stored();

        publisher.send(message).await().indefinitely();
        assertThat(stored()).isEqualTo(before + 1);

        publisher.send(message).await().indefinitely();
        assertThat(stored()).isEqualTo(before + 1);
    }

    private long stored() {
        return client.streamManagement().stream("PTA_BOOKING").await().indefinitely().streamState().messageCount();
    }
}
