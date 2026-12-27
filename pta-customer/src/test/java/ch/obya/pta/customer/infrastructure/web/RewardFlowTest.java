package ch.obya.pta.customer.infrastructure.web;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonObject;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.application.CustomerService;
import ch.obya.pta.customer.application.RewardService;
import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.RewardRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.EmailAddress;
import ch.obya.pta.customer.domain.vo.SubscriptionId;
import ch.obya.pta.customer.infrastructure.messaging.BookingEventsConsumer;

import static ch.obya.pta.customer.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/** What clients get for the new clients they bring. A business of its own per test; pta-shopping, pta-tenant stubbed. */
@QuarkusTest
@ConnectWireMock
class RewardFlowTest {

    static final Duration AWAIT = Duration.ofSeconds(10);
    static final String OWNER = "{\"kind\":\"OWNER\",\"id\":\"account-1\",\"name\":\"Lia\"}";

    WireMock wiremock;

    @Inject
    MockMailbox mailbox;
    @Inject
    CustomerRepository customers;
    @Inject
    CustomerService customerService;
    @Inject
    RewardRepository rewards;
    @Inject
    RewardService service;
    @Inject
    Tenants tenants;
    @Inject
    BookingEventsConsumer events;

    String business;
    String zumba;
    String yoga;
    String pass;
    String yearly;

    @BeforeEach
    void business() {
        mailbox.clear();
        business = "studio-" + System.nanoTime();
        wiremock.register(get(urlPathEqualTo("/tenants/" + business)).willReturn(okJson("""
                {"id":"%1$s","name":"Studio Été","demo":false,"currency":"CHF",
                 "hosts":[{"host":"%1$s.example.test","portal":"WWW"}],
                 "brand":{"defaultLanguage":"fr","languages":["fr","de","en"],"contact":{"email":"hello@studio.test"}}}""".formatted(business))));
        zumba = article("Zumba", "", "SESSION");
        yoga = article("Yoga", "", "SESSION");
        pass = article("Carte 10", "\"quota\":{\"min\":0,\"max\":10},", "PASS", "THREE_MONTHS");
        yearly = article("Annuel", "", "SUBSCRIPTION", "ONE_YEAR");
        as(business).contentType("application/json").body("""
                {"sessions":["%s","%s"],"clientsMayInvite":true,"perClientPerYear":5}""".formatted(zumba, yoga))
                .when().put("/invitation-settings").then().statusCode(200);
    }

    private String article(String name, String more, String... tags) {
        var id = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + id)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"%s"},%s"profile":[%s]}""".formatted(id, name, more,
                String.join(",", List.of(tags).stream().map("{\"name\":\"%s\"}"::formatted).toList())))));
        return id;
    }

    private ValidatableResponse settings(boolean invitations, String gifts) {
        return as(business).contentType("application/json").body("{\"forInvitations\":%s,\"forGifts\":{%s}}".formatted(invitations, gifts))
                .when().put("/reward-settings").then();
    }

    private String customer(String email) {
        var customer = Samples.oneCustomer.get();
        customer.modify().reconnect(new EmailAddress(email), null).done();
        stored(() -> customers.save(customer));
        return customer.id().id().toString();
    }

    private String customer() {
        return customer(address());
    }

    private static String address() {
        return "guest.%d@example.test".formatted(System.nanoTime());
    }

    private static String client(String id) {
        return "{\"kind\":\"CUSTOMER\",\"id\":\"%s\"}".formatted(id);
    }

    private <T> T stored(Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of(business), work).await().atMost(AWAIT);
    }

    private String token(String address, String page) {
        var match = Pattern.compile("/" + page + "#([A-Za-z0-9_-]{43})\\b").matcher(mailbox.getMailsSentTo(address).getLast().getText());
        assertThat(match.find()).isTrue();
        return match.group(1);
    }

    /** Someone invited registers and has their free pass; their id. */
    private String invited(String inviter) {
        var address = address();
        as(business).contentType("application/json").body("{\"address\":\"%s\",\"language\":\"de\",\"inviter\":%s}".formatted(address, inviter))
                .when().post("/invitations").then().statusCode(201);
        var friend = customer();
        as(business).contentType("application/json").body("""
                {"token":"%s","customer":"%s","session":"%s","registering":true}""".formatted(token(address, "invitation"), friend, zumba))
                .when().post("/invitations/acceptance").then().statusCode(200);
        return friend;
    }

    /** A paid gift of a client's; its token. */
    private String offered(String giver, String article) {
        var address = address();
        var id = as(business).contentType("application/json").body("""
                {"address":"%s","language":"en","message":"","article":"%s","giver":%s}""".formatted(address, article, giver))
                .when().post("/gifts").then().statusCode(201).extract().<String>path("id");
        if (!OWNER.equals(giver)) as(business).when().put("/gifts/{id}/payment/{order}", id, "order-" + id).then().statusCode(200);
        return token(address, "gift");
    }

    private void accept(String token, String customer) {
        as(business).contentType("application/json").body("{\"token\":\"%s\",\"customer\":\"%s\"}".formatted(token, customer))
                .when().post("/gifts/acceptance").then().statusCode(200);
    }

    private ValidatableResponse subscriptions(String customer) {
        return as(business).when().get("/customers/{id}/subscriptions", customer).then().statusCode(200);
    }

    private ValidatableResponse earned(String client) {
        return as(business).queryParam("client", client).when().get("/rewards").then().statusCode(200);
    }

    private ValidatableResponse choose(String reward, String client, String session) {
        return as(business).contentType("application/json").body("{\"client\":\"%s\",\"session\":\"%s\"}".formatted(client, session))
                .when().post("/rewards/{id}/choice", reward).then();
    }

    private void booking(String type, String customer, String subscription, String session) {
        var acknowledged = new AtomicBoolean();
        events.on(Message.of(new JsonObject().put("id", UUID.randomUUID().toString()).put("type", type).put("occurredAt", Instant.now().toString())
                .put("session", session).put("participant", customer).put("subscription", subscription).put("tenant", business), () -> {
            acknowledged.set(true);
            return CompletableFuture.completedFuture(null);
        })).await().atMost(AWAIT);
        assertThat(acknowledged).isTrue();
    }

    /** Their only pass pays for a session: its booking is confirmed. */
    private String booked(String customer) {
        var session = UUID.randomUUID().toString();
        String held = subscriptions(customer).extract().path("[0].id.id");
        booking("SubscriptionCharged", customer, held, session);
        return session;
    }

    private void tell() {
        service.tell().await().atMost(AWAIT);
    }

    @Test
    void a_friend_who_books_brings_one_session_to_choose() {
        settings(true, "").statusCode(200);
        var address = address();
        var client = customer(address);
        var friend = invited(client(client));
        earned(client).body("$", hasSize(0));

        var session = booked(friend);
        booked(friend);
        // kept when the friend cancels, and once however often they book
        booking("SubscriptionCredited", friend, subscriptions(friend).extract().path("[0].id.id"), session);
        earned(client).body("$", hasSize(1), "[0].kind", equalTo("SESSION"), "[0].source", equalTo("INVITATION"), "[0].state", equalTo("TO_CHOOSE"),
                "[0].sessions", contains(zumba, yoga), "[0].friend", equalTo(friend), "[0].from", nullValue(), "[0].chooseBefore", notNullValue());
        subscriptions(client).body("$", hasSize(0));

        tell();
        tell();
        var mails = mailbox.getMailsSentTo(address);
        assertThat(mails).hasSize(1);
        assertThat(mails.getFirst().getSubject()).isEqualTo("Merci ! Voici votre récompense chez Studio Été");
        assertThat(mails.getFirst().getReplyTo()).isEqualTo("hello@studio.test");
        assertThat(mails.getFirst().getText()).contains("Une séance offerte, à choisir", "https://" + business + ".example.test/?reward=choose")
                .doesNotContain("Doe", friend, "{");
        assertThat(mails.getFirst().getHtml()).contains("Choisir ma séance").doesNotContain("{");

        String reward = earned(client).extract().path("[0].id");
        choose(reward, friend, yoga).statusCode(404).body("code", equalTo("RewardUnknown"));
        choose(reward, client, article("Boxe", "", "SESSION")).statusCode(422).body("code", equalTo("SessionNotOffered"));
        choose(reward, client, yoga).statusCode(204);
        choose(reward, client, yoga).statusCode(204);
        choose(reward, client, zumba).statusCode(409).body("code", equalTo("RewardNotOpen"));
        subscriptions(client).body("$", hasSize(1), "[0].articleId.id", equalTo(yoga), "[0].offered", equalTo(true), "[0].reward", equalTo(true),
                "[0].credits", equalTo(1), "[0].validity.to", equalTo(LocalDate.now().plusMonths(1).minusDays(1).toString()));
        earned(client).body("[0].state", equalTo("GIVEN"), "[0].article", equalTo(yoga), "[0].sessions", hasSize(0));
        // a reward does not take the trial away, nor bring another
        as(business).when().get("/customers/{id}/purchases/newcomer", client).then().body("newcomer", equalTo(true));
        booked(client);
        as(business).when().get("/rewards").then().body("$", hasSize(1));
    }

    @Test
    void nothing_until_the_owner_says_so_nor_for_others() {
        var client = customer();
        booked(invited(client(client)));
        settings(true, "").statusCode(200);
        booked(invited(OWNER));
        // the business's own free pass for the same session, once the invitation's is used
        settings(false, "");
        var friend = invited(client(client));
        booked(friend);
        settings(true, "");
        var other = stored(() -> customerService.offerSession(new CustomerId(UUID.fromString(friend)), new ArticleId(UUID.fromString(zumba))));
        booking("SubscriptionCharged", friend, other.id().id().toString(), UUID.randomUUID().toString());
        as(business).when().get("/rewards").then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    void a_pass_given_before_passes_had_their_invitations_id_counts_too() {
        settings(true, "");
        var client = customer();
        var friend = invited(client(client));
        // as it was then: a pass with an id of its own
        stored(() -> customers.findOne(new CustomerId(UUID.fromString(friend))).flatMap(c -> {
            var before = Samples.oneCustomer.get();
            var again = new ch.obya.pta.customer.domain.aggregate.Customer(c.id(), before.state().person(), before.state().deliveryAddress(),
                    null, c.state().emailAddress(), null, null);
            again.offer(SubscriptionId.create(), new ArticleId(UUID.fromString(zumba)), LocalDate.now(), false);
            return customers.save(again);
        }));
        booked(friend);
        earned(client).body("$", hasSize(1));
    }

    @Test
    void one_still_holding_the_session_chooses_another() {
        settings(true, "");
        var client = customer();
        stored(() -> customerService.offerSession(new CustomerId(UUID.fromString(client)), new ArticleId(UUID.fromString(zumba))));
        booked(invited(client(client)));
        String reward = earned(client).extract().path("[0].id");
        choose(reward, client, zumba).statusCode(409).body("code", equalTo("FreePassAlreadyHeld"));
        earned(client).body("[0].state", equalTo("TO_CHOOSE"));
        choose(reward, client, yoga).statusCode(204);
    }

    @Test
    void a_session_is_chosen_within_a_year() {
        settings(true, "");
        var client = customer();
        booked(invited(client(client)));
        String reward = earned(client).extract().path("[0].id");
        stored(() -> rewards.change(UUID.fromString(reward), r -> new Reward(r.id(), r.source(), r.client(), r.friend(), r.kind(), null, null, 1,
                r.sessions(), Instant.now().minus(367, ChronoUnit.DAYS), r.status(), null, null, true, null)));
        earned(client).body("[0].state", equalTo("EXPIRED"), "[0].sessions", hasSize(0));
        choose(reward, client, zumba).statusCode(409).body("code", equalTo("RewardNotOpen"));
    }

    @Test
    void a_new_client_who_uses_a_pass_brings_sessions_beside_the_one_held() {
        settings(false, "\"%s\":2".formatted(pass)).statusCode(200);
        var address = address();
        var client = customer(address);
        accept(offered(OWNER, pass), client);
        var token = offered(client(client), pass);
        // what was announced counts, whatever the owner decides since
        settings(false, "").statusCode(200);
        var friend = customer();
        accept(token, friend);
        accept(token, friend);
        subscriptions(client).body("$", hasSize(2), "findAll { it.reward }.size()", equalTo(1), "find { it.reward }.credits", equalTo(2),
                "find { it.reward }.offered", equalTo(false), "find { it.reward }.articleId.id", equalTo(pass),
                "find { it.reward }.validity.from", equalTo(LocalDate.now().toString()),
                "find { it.reward }.validity.to", equalTo(LocalDate.now().plusMonths(3).minusDays(1).toString()));
        earned(client).body("$", hasSize(1), "[0].kind", equalTo("SESSIONS"), "[0].amount", equalTo(2), "[0].state", equalTo("GIVEN"),
                "[0].articleName", equalTo("Carte 10"), "[0].chooseBefore", nullValue());
        tell();
        assertThat(mailbox.getMailsSentTo(address).getLast().getText()).contains("Carte 10 : 2 séances offertes");
        // they go on buying the same pass after the one they hold
        accept(offered(OWNER, pass), client);
        assertThat(subscriptions(client).extract().jsonPath().<String>getList("validity.from")).contains(LocalDate.now().plusMonths(3).toString());
    }

    @Test
    void a_new_client_who_uses_a_subscription_brings_months_after_the_one_held() {
        settings(false, "\"%s\":1".formatted(yearly)).statusCode(200);
        var client = customer();
        accept(offered(OWNER, yearly), client);
        accept(offered(client(client), yearly), customer());
        var end = LocalDate.now().plusYears(1);
        subscriptions(client).body("find { it.reward }.validity.from", equalTo(end.toString()),
                "find { it.reward }.validity.to", equalTo(end.plusMonths(1).minusDays(1).toString()), "find { it.reward }.quota", nullValue());

        // without one, from today, and still a newcomer
        var other = customer();
        accept(offered(client(other), yearly), customer());
        subscriptions(other).body("$", hasSize(1), "[0].validity.from", equalTo(LocalDate.now().toString()));
        as(business).when().get("/customers/{id}/purchases/newcomer", other).then().body("newcomer", equalTo(true));
    }

    @Test
    void only_a_new_client_brings_something_and_not_oneself() {
        settings(true, "\"%s\":2".formatted(pass));
        var client = customer();
        var known = customer();
        accept(offered(OWNER, pass), known);
        accept(offered(client(client), pass), known);
        accept(offered(client(client), pass), client);
        accept(offered(client(client), yearly), customer());
        as(business).when().get("/rewards").then().body("$", hasSize(0));
    }

    @Test
    void only_what_is_on_sale_may_bring_something() {
        settings(false, "\"%s\":1".formatted(zumba)).statusCode(422).body("code", equalTo("NotGiftable"));
        settings(false, "\"%s\":0".formatted(pass)).statusCode(400);
        settings(false, "\"%s\":51".formatted(pass)).statusCode(400);
        settings(false, "\"%s\":13".formatted(yearly)).statusCode(422).body("code", equalTo("RewardInvalid"));
        as(business).when().get("/reward-settings").then().statusCode(200).body("forInvitations", equalTo(false), "forGifts.size()", equalTo(0));
        settings(true, "\"%s\":12,\"%s\":50".formatted(yearly, pass)).statusCode(200);
        as(business).when().get("/reward-settings").then().body("forInvitations", equalTo(true), "forGifts.'%s'".formatted(yearly), equalTo(12));
    }

    @Test
    void another_business_sees_none() {
        settings(true, "");
        var client = customer();
        booked(invited(client(client)));
        String reward = earned(client).extract().path("[0].id");
        business = "other-" + System.nanoTime();
        earned(client).body("$", hasSize(0));
        choose(reward, client, zumba).statusCode(404);
        as(business).when().get("/reward-settings").then().body("forInvitations", equalTo(false));
    }
}
