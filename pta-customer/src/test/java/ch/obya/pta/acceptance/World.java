package ch.obya.pta.acceptance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.eclipse.microprofile.reactive.messaging.spi.Connector;

import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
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

/** What one scenario has done so far: who it speaks of, a client of its own, their pass, and the last answer. */
@ScenarioScope
public class World {

    /** What François Marques sells, as pta-shopping's seed and examples know it. */
    static final String CARD = "50000000-0000-0000-0000-000000000004";
    static final String PERSONAL_TRAINING_CARD = "50000000-0000-0000-0000-000000000002";
    static final String MONTHLY = "50000000-0000-0000-0000-000000000003";
    static final String TRIAL = "50000000-0000-0000-0000-000000000005";
    static final String BOOTCAMP = "10000000-0000-0000-0000-000000000003";

    @Inject
    @Connector(TestingConnector.CONNECTOR)
    TestingConnector connector;
    @Inject
    CustomerRepository customers;
    @Inject
    Tenants tenants;

    // private: the steps hold a proxy of this bean, whose own fields are nobody's
    private String client;
    /** the pass spoken of first */
    private String pass;
    private Response answer;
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

    RequestSpecification business() {
        return Tenancy.as(Tenancy.FRANCOIS).contentType("application/json");
    }

    /** A new client; {@code left} sessions of a 10-session card valid between these days, when they hold one. */
    void meet(String name, LocalDate from, LocalDate to, Integer left) {
        var customer = Samples.oneCustomer.get();
        customer.modify().rename(new Name(name), null)
                .reconnect(new EmailAddress("%s.%d@example.test".formatted(name.toLowerCase(), System.nanoTime())), null).done();
        if (left != null) {
            var held = new Subscription(new Validity(from, to), new Quota(0, 10), left, new ArticleId(UUID.fromString(CARD)));
            customer.add(held);
            pass = held.id().id().toString();
        }
        tenants.run(TenantId.of(Tenancy.FRANCOIS), () -> customers.save(customer)).await().atMost(Duration.ofSeconds(10));
        client = customer.id().id().toString();
    }

    void meet(String name) {
        meet(name, null, null, null);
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
                .put("session", session).put("participant", client).put("subscription", pass).put("tenant", Tenancy.FRANCOIS);
    }

    /** Another class than the one spoken of until now. */
    void anotherClass() {
        session = UUID.randomUUID().toString();
    }

    /** Sends the message; done once pta-customer has dealt with it. */
    CompletableFuture<Void> send(JsonObject event) {
        var dealtWith = new CompletableFuture<Void>();
        connector.<Message<JsonObject>>incoming("booking-events").deliver(Message.of(event, () -> {
            dealtWith.complete(null);
            return CompletableFuture.completedFuture(null);
        }, failure -> {
            dealtWith.completeExceptionally(failure);
            return CompletableFuture.completedFuture(null);
        }));
        return dealtWith.orTimeout(10, TimeUnit.SECONDS);
    }
}
