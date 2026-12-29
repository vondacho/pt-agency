package ch.obya.pta.acceptance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import jakarta.inject.Inject;

import org.eclipse.microprofile.config.ConfigProvider;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.Metadata;
import org.eclipse.microprofile.reactive.messaging.spi.Connector;

import io.quarkiverse.cucumber.ScenarioScope;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.MessageMetadata;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.NotAcknowledgeMetadata;
import io.quarkus.mailer.MockMailbox;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.smallrye.mutiny.Uni;
import io.smallrye.reactive.messaging.memory.TestingConnector;
import io.vertx.core.json.JsonObject;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.Tenancy;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.EmailAddress;

import static org.assertj.core.api.Assertions.assertThat;

/** What one scenario has done so far: its people, the client it speaks of now, their pass, and the last answer. */
@ScenarioScope
public class World {

    /** What Fabien Gérard sells, as pta-shopping's seed and examples know it. */
    static final String CARD = "50000000-0000-0000-0000-000000000004";
    static final String PERSONAL_TRAINING_CARD = "50000000-0000-0000-0000-000000000002";
    static final String MONTHLY = "50000000-0000-0000-0000-000000000003";
    static final String YEARLY = "50000000-0000-0000-0000-000000000001";
    static final String TRIAL = "50000000-0000-0000-0000-000000000005";
    static final String BOOTCAMP = "10000000-0000-0000-0000-000000000003";

    @Inject
    @Connector(TestingConnector.CONNECTOR)
    TestingConnector connector;
    @Inject
    CustomerRepository customers;
    @Inject
    Tenants tenants;
    @Inject
    MockMailbox mailbox;

    // private: the steps hold a proxy of this bean, whose own fields are nobody's
    private final Map<String, String> clients = new HashMap<>();
    private final Map<String, String> addresses = new HashMap<>();
    private String client;
    /** the pass spoken of first */
    private String pass;
    private Response answer;
    /** why it would be refused */
    private String reason;
    private Instant clock = Instant.now();
    /** the booking spoken of */
    private String session = UUID.randomUUID().toString();
    private JsonObject booking;

    String client() {
        return client;
    }

    String pass() {
        return pass;
    }

    void speakOfPass(String id) {
        pass = id;
    }

    Response answer() {
        return answer;
    }

    void answered(Response response) {
        answer = response;
    }

    /** The answer to what may be refused, for this reason only. */
    void answered(Response response, String reason) {
        answer = response;
        this.reason = reason;
    }

    String reason() {
        return reason;
    }

    /** Their e-mail address, before they are clients too. */
    String address(String name) {
        return addresses.computeIfAbsent(name, n -> "%s.%d@example.test".formatted(n.toLowerCase().replace(' ', '.'), System.nanoTime()));
    }

    /** The client of this name, a new one when the scenario has not met them yet; it speaks of them from now on. */
    String speakOf(String name) {
        if (!clients.containsKey(name)) meet(name);
        client = clients.get(name);
        return client;
    }

    /** The token of the link in the last e-mail sent to them. */
    String link(String name, String page) {
        var link = Pattern.compile("/" + page + "#([A-Za-z0-9_-]{43})\\b").matcher(mailbox.getMailsSentTo(address(name)).getLast().getText());
        assertThat(link.find()).isTrue();
        return link.group(1);
    }

    int mailsTo(String name) {
        var mails = mailbox.getMailsSentTo(address(name));
        return mails == null ? 0 : mails.size();
    }

    <T> T stored(Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of(Tenancy.FABIEN), work).await().atMost(Duration.ofSeconds(10));
    }

    RequestSpecification business() {
        return Tenancy.as(Tenancy.FABIEN).contentType("application/json");
    }

    /** A new client; {@code left} sessions of a 10-session card valid between these days, when they hold one. */
    void meet(String name, LocalDate from, LocalDate to, Integer left) {
        meet(name, left == null ? null : new Subscription(new Validity(from, to), new Quota(0, 10), left, new ArticleId(UUID.fromString(CARD))));
    }

    /** A new client who holds an unlimited subscription between these days. */
    void meet(String name, String article, LocalDate from, LocalDate to) {
        meet(name, new Subscription(new Validity(from, to), null, 0, new ArticleId(UUID.fromString(article))));
    }

    private void meet(String name, Subscription held) {
        var customer = Samples.oneCustomer.get();
        customer.modify().rename(new Name(name), null).reconnect(new EmailAddress(address(name)), null).done();
        if (held != null) {
            customer.add(held);
            pass = held.id().id().toString();
        }
        stored(() -> customers.save(customer));
        client = customer.id().id().toString();
        clients.put(name, client);
    }

    void meet(String name) {
        meet(name, (Subscription) null);
    }

    List<Map<String, Object>> subscriptions() {
        return business().get("/customers/{id}/subscriptions", client).then().statusCode(200).extract().path("");
    }

    Map<String, Object> passSpokenOf() {
        return subscriptions().stream().filter(s -> ((Map<?, ?>) s.get("id")).get("id").equals(pass)).findFirst().orElseThrow();
    }

    static LocalDate day(Map<String, Object> subscription, String which) {
        return LocalDate.parse((String) ((Map<?, ?>) subscription.get("validity")).get(which));
    }

    Response pay(String article, LocalDate from, String order) {
        return business().body(from == null ? Map.of("articleId", article) : Map.of("articleId", article, "from", from.toString()))
                .put("/customers/{id}/purchases/{order}", client, order);
    }

    Response wantsToBuy(String article) {
        return business().queryParam("article", article).get("/customers/{id}/purchases/eligibility", client);
    }

    /** The booking of a class with the pass, confirmed: as pta-booking will announce it. */
    JsonObject booked() {
        booking = event("SubscriptionCharged");
        return booking;
    }

    JsonObject booking() {
        return booking;
    }

    JsonObject cancelled() {
        return event("SubscriptionCredited");
    }

    /** What pta-booking says, each thing after the former whatever the order it comes in. */
    private JsonObject event(String type) {
        clock = clock.plusMillis(1);
        return new JsonObject().put("id", UUID.randomUUID().toString()).put("type", type).put("occurredAt", clock.toString())
                .put("session", session).put("participant", client).put("subscription", pass).put("tenant", Tenancy.FABIEN);
    }

    /** Another class than the one spoken of until now. */
    void anotherClass() {
        session = UUID.randomUUID().toString();
    }

    /**
     * The message as JetStream gives it, for the {@code time}-th time. Null once pta-customer has dealt with it; else how long
     * it asks to wait before it is given again.
     */
    Duration give(JsonObject event, int time) {
        var again = new CompletableFuture<Duration>();
        var message = Message.of(event, Metadata.of(new Delivery(time)), acknowledged -> {
            again.complete(null);
            return CompletableFuture.completedFuture(null);
        }, (failure, asked) -> {
            again.complete(StreamSupport.stream(asked.spliterator(), false).filter(NotAcknowledgeMetadata.class::isInstance)
                    .findFirst().flatMap(m -> ((NotAcknowledgeMetadata) m).withDelay()).orElse(Duration.ZERO));
            return CompletableFuture.completedFuture(null);
        });
        connector.<Message<JsonObject>>incoming("booking-events").deliver(message);
        return again.orTimeout(20, TimeUnit.SECONDS).join();
    }

    /** What JetStream says of a message it gives. */
    private record Delivery(int deliveredCount) implements MessageMetadata {

        @Override
        public String stream() {
            return "PTA_BOOKING";
        }

        @Override
        public String consumer() {
            return "pta-customer";
        }

        @Override
        public long streamSequence() {
            return 1;
        }

        @Override
        public long consumerSequence() {
            return deliveredCount;
        }

        @Override
        public ZonedDateTime timestamp() {
            return ZonedDateTime.now();
        }
    }

    /** How many times JetStream gives a message, as pta-customer asks. */
    static int deliveries() {
        return ConfigProvider.getConfig().getOptionalValue("quarkus.messaging.nats.consumers.customer.max-deliver", Integer.class)
                .filter(most -> most > 0).orElse(Integer.MAX_VALUE);
    }

    /** Sends the message; done once pta-customer has dealt with it. */
    CompletableFuture<Void> send(JsonObject event) {
        return send("booking-events", event);
    }

    CompletableFuture<Void> send(String channel, JsonObject event) {
        var dealtWith = new CompletableFuture<Void>();
        connector.<Message<JsonObject>>incoming(channel).deliver(Message.of(event, () -> {
            dealtWith.complete(null);
            return CompletableFuture.completedFuture(null);
        }, failure -> {
            dealtWith.completeExceptionally(failure);
            return CompletableFuture.completedFuture(null);
        }));
        return dealtWith.orTimeout(10, TimeUnit.SECONDS);
    }
}
