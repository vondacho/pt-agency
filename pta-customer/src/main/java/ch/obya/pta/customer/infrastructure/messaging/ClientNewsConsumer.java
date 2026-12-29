package ch.obya.pta.customer.infrastructure.messaging;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;
import org.jboss.logging.Logger;

import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.NotAcknowledgeMetadata;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.application.NewsService;
import ch.obya.pta.customer.domain.aggregate.News;

/**
 * What pta-booking asks to tell the clients of their sessions (ClientNews): kept here, then told by e-mail. A failure of
 * our own (database) is retried at once, then the message is given again later ({@link Redelivery}); one we cannot read is
 * logged and acknowledged. On a durable consumer of its own, pta-customer-news: JetStream never changes the subjects of
 * one that exists.
 */
@ApplicationScoped
public class ClientNewsConsumer {

    private static final Logger LOG = Logger.getLogger(ClientNewsConsumer.class);

    /**
     * pta-booking's message (ClientNewsMessage).
     *
     * @param tenant the business it happened in
     * @param word   a few words of the business; may be absent
     */
    public record ClientNews(UUID id, String type, Instant occurredAt, String tenant, UUID participant, News.Kind news, String word,
                             List<News.Session> sessions) {
    }

    @Inject
    NewsService service;

    @Inject
    Tenants tenants;

    /** The business of a message that names none. */
    @ConfigProperty(name = "pta.tenant.legacy")
    String legacy;

    @Incoming("client-news")
    public Uni<Void> on(Message<JsonObject> message) {
        return Uni.createFrom().deferred(() -> keep(message.getPayload())).onItemOrFailure().transformToUni((done, failure) -> {
            if (failure == null) return Uni.createFrom().completionStage(message.ack());
            if (unreadable(failure)) {
                LOG.errorf("client news %s set aside: %s", message.getPayload().getString("id"), failure.getMessage());
                return Uni.createFrom().completionStage(message.ack());
            }
            LOG.warnf("client news %s not kept: %s", message.getPayload().getString("id"), failure.getMessage());
            return Uni.createFrom().completionStage(message.nack(failure, Metadata.of(NotAcknowledgeMetadata.of(Redelivery.after(message)))));
        });
    }

    private Uni<Void> keep(JsonObject json) {
        var told = json.mapTo(ClientNews.class);
        if (told.id() == null || told.participant() == null || told.news() == null || told.sessions() == null || told.sessions().isEmpty()
                || told.sessions().stream().anyMatch(s -> s.title() == null || s.start() == null)) {
            throw new IllegalArgumentException("incomplete");
        }
        var news = News.of(told.id(), told.news(), told.participant(), told.word(), told.sessions(), Instant.now().truncatedTo(ChronoUnit.SECONDS));
        return tenants.run(TenantId.of(told.tenant() == null ? legacy : told.tenant()), () -> service.hear(news))
                .onFailure(f -> !unreadable(f)).retry().withBackOff(Duration.ofMillis(200), Duration.ofSeconds(2)).atMost(3);
    }

    private static boolean unreadable(Throwable f) {
        return f instanceof IllegalArgumentException;
    }
}
