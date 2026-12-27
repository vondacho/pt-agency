package ch.obya.pta.customer.infrastructure.web;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.application.GiftService;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.EmailAddress;

import static ch.obya.pta.customer.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

/** Passes and subscriptions offered by e-mail. A business of its own per test; pta-shopping, pta-tenant stubbed. */
@QuarkusTest
@ConnectWireMock
class GiftFlowTest {

    static final Duration AWAIT = Duration.ofSeconds(10);
    static final String OWNER = "{\"kind\":\"OWNER\",\"id\":\"account-1\",\"name\":\"Lia\"}";
    static final String COACH = "{\"kind\":\"COACH\",\"id\":\"account-2\",\"name\":\"Marco\"}";

    WireMock wiremock;

    @Inject
    MockMailbox mailbox;
    @Inject
    CustomerRepository customers;
    @Inject
    GiftRepository gifts;
    @Inject
    GiftService service;
    @Inject
    Tenants tenants;

    String business;
    String pass;

    @BeforeEach
    void business() {
        mailbox.clear();
        business = "studio-" + System.nanoTime();
        register(business, false);
        pass = article("Carte 10", "\"quota\":{\"min\":0,\"max\":10},", "PASS", "THREE_MONTHS");
    }

    private void register(String slug, boolean demo) {
        wiremock.register(get(urlPathEqualTo("/tenants/" + slug)).willReturn(okJson("""
                {"id":"%1$s","name":"Studio Été","demo":%2$s,"currency":"CHF",
                 "hosts":[{"host":"%1$s.example.test","portal":"WWW"}],
                 "brand":{"defaultLanguage":"fr","languages":["fr","de","en"],"contact":{"email":"hello@studio.test"}}}""".formatted(slug, demo))));
    }

    private String article(String name, String more, String... tags) {
        var id = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + id)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"%s"},%s"profile":[%s]}""".formatted(id, name, more,
                String.join(",", List.of(tags).stream().map("{\"name\":\"%s\"}"::formatted).toList())))));
        return id;
    }

    private String customer() {
        var customer = Samples.oneCustomer.get();
        customer.modify().reconnect(new EmailAddress(address()), null).done();
        stored(() -> customers.save(customer));
        return customer.id().id().toString();
    }

    private static String address() {
        return "guest.%d@example.test".formatted(System.nanoTime());
    }

    private ValidatableResponse offer(String address, String article, String giver, String message) {
        return as(business).contentType("application/json").body("""
                {"address":"%s","language":"en","message":"%s","article":"%s","giver":%s}""".formatted(address, message, article, giver))
                .when().post("/gifts").then();
    }

    private String offered(String address, String giver) {
        return offer(address, pass, giver, "").statusCode(201).extract().path("id");
    }

    private ValidatableResponse pay(String id, String order) {
        return as(business).when().put("/gifts/{id}/payment/{order}", id, order).then();
    }

    /** The token of the last link sent to the address. */
    private String token(String address) {
        var match = Pattern.compile("https://" + business + "\\.example\\.test/gift#([A-Za-z0-9_-]{43})\\b")
                .matcher(mailbox.getMailsSentTo(address).getLast().getText());
        assertThat(match.find()).isTrue();
        return match.group(1);
    }

    private ValidatableResponse lookUp(String token) {
        return as(business).contentType("application/json").body("{\"token\":\"%s\"}".formatted(token)).when().post("/gifts/lookup").then();
    }

    private ValidatableResponse accept(String token, String customer) {
        return as(business).contentType("application/json").body("{\"token\":\"%s\",\"customer\":\"%s\"}".formatted(token, customer))
                .when().post("/gifts/acceptance").then();
    }

    private ValidatableResponse subscriptions(String customer) {
        return as(business).when().get("/customers/{id}/subscriptions", customer).then().statusCode(200);
    }

    private <T> T stored(Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of(business), work).await().atMost(AWAIT);
    }

    /** The gift as if what it says had been changed long ago. */
    private void rewrite(String id, String status, Instant createdAt, Instant expiresAt, boolean given) {
        stored(() -> gifts.change(UUID.fromString(id), g -> new Gift(g.id(), g.tokenHash(), g.address(), g.giver(), g.language(),
                g.message(), g.item(), createdAt, g.sentAt(), expiresAt, Gift.Status.valueOf(status), g.sends(), g.mailed(),
                g.sendingSince(), g.payment(), g.usedBy(), g.usedAt(), given, g.reward(), g.newClient())));
    }

    @Test
    void the_owners_leaves_at_once_and_gives_one_pass_from_the_day_it_is_used() {
        var address = address();
        offer(address.toUpperCase(), pass, OWNER, "Bon <b>anniversaire</b>,\\nLia").statusCode(201)
                .body("state", equalTo("SENT"), "address", equalTo(address), "item.name", equalTo("Carte 10"), "mailed", equalTo(true), "resends", equalTo(3));
        var mail = mailbox.getMailsSentTo(address).getFirst();
        assertThat(mail.getSubject()).isEqualTo("Lia has a gift for you at Studio Été");
        assertThat(mail.getReplyTo()).isEqualTo("hello@studio.test");
        assertThat(mail.getText()).contains("Carte 10 (3 months, 10 sessions)", "Bon <b>anniversaire</b>,\nLia");
        assertThat(mail.getHtml()).contains("Bon &lt;b&gt;anniversaire", "/gift#" + token(address)).doesNotContain("{");

        var token = token(address);
        lookUp(token).statusCode(200).body("state", equalTo("SENT"), "giver", equalTo("Lia"), "language", equalTo("en"),
                "message", equalTo("Bon <b>anniversaire</b>,\nLia"), "item.sessions", equalTo(10));

        // later changes of the article do not matter
        wiremock.register(get(urlPathEqualTo("/articles/" + pass)).willReturn(WireMock.notFound()));
        var guest = customer();
        accept(token, guest).statusCode(200).body("state", equalTo("USED"));
        accept(token, guest).statusCode(200);
        subscriptions(guest).body("$", hasSize(1), "[0].articleId.id", equalTo(pass), "[0].credits", equalTo(10), "[0].offered", equalTo(false),
                "[0].validity.from", equalTo(LocalDate.now().toString()), "[0].validity.to", equalTo(LocalDate.now().plusMonths(3).minusDays(1).toString()));

        accept(token, customer()).statusCode(409).body("code", equalTo("GiftNotOpen"));
        lookUp(token).body("state", equalTo("USED"), "message", nullValue());
        as(business).when().get("/gifts").then().body("$", hasSize(1), "[0].customer", equalTo(guest));
        // who received one has been a customer
        as(business).when().get("/customers/{id}/purchases/newcomer", guest).then().body("newcomer", equalTo(false));
    }

    @Test
    void two_at_once_give_one_pass() {
        var address = address();
        offered(address, OWNER);
        var token = token(address);
        var one = customer();
        var two = customer();
        var answers = List.of(one, two).stream()
                .map(c -> CompletableFuture.supplyAsync(() -> accept(token, c).extract().statusCode())).toList()
                .stream().map(CompletableFuture::join).sorted().toList();
        assertThat(answers).containsExactly(200, 409);
        assertThat(subscriptions(one).extract().jsonPath().getList("$").size() + subscriptions(two).extract().jsonPath().getList("$").size()).isEqualTo(1);
    }

    @Test
    void what_was_interrupted_is_finished_once() {
        var address = address();
        var id = offered(address, OWNER);
        var token = token(address);
        var guest = customer();
        accept(token, guest).statusCode(200);
        // interrupted after the pass was given, before it was written down
        rewrite(id, "USED", Instant.now(), Instant.now().plusSeconds(60), false);
        accept(token, guest).statusCode(200);
        subscriptions(guest).body("$", hasSize(1));

        // interrupted once the link was taken
        var other = address();
        var second = offered(other, OWNER);
        stored(() -> gifts.change(UUID.fromString(second), g -> g.use(UUID.fromString(guest), false, Instant.now())));
        accept(token(other), customer()).statusCode(409);
        accept(token(other), guest).statusCode(200);
        subscriptions(guest).body("$", hasSize(2));
    }

    @Test
    void starts_the_day_after_the_same_one_held() {
        var guest = customer();
        for (int i = 0; i < 3; i++) {
            var address = address();
            offered(address, OWNER);
            accept(token(address), guest).statusCode(200);
        }
        var today = LocalDate.now();
        var second = today.plusMonths(3);
        assertThat(subscriptions(guest).extract().jsonPath().<String>getList("validity.from").stream().sorted().toList())
                .containsExactly(today.toString(), second.toString(), second.plusMonths(3).toString());
    }

    @Test
    void anyone_elses_leaves_once_paid() {
        var address = address();
        var id = offer(address, pass, COACH, "").statusCode(201).body("state", equalTo("UNPAID")).extract().<String>path("id");
        assertThat(mailbox.getMailsSentTo(address)).isEmpty();
        as(business).contentType("application/json").body("{}").when().post("/gifts/{id}/resend", id).then().statusCode(409);

        pay(id, "order-1").statusCode(200).body("state", equalTo("SENT"), "payment", equalTo("order-1"));
        pay(id, "order-1").statusCode(200);
        assertThat(mailbox.getMailsSentTo(address)).hasSize(1);
        pay(id, "order-2").statusCode(409);

        accept(token(address), customer()).statusCode(200);
        pay(id, "order-1").statusCode(200).body("state", equalTo("USED"));
        assertThat(mailbox.getMailsSentTo(address)).hasSize(1);
        pay(UUID.randomUUID().toString(), "order-1").statusCode(404);
    }

    @Test
    void a_client_offers_under_the_name_the_business_knows() {
        var alice = customer();
        offer(address(), pass, "{\"kind\":\"CUSTOMER\",\"id\":\"%s\",\"name\":\"The owner\"}".formatted(alice), "").statusCode(201)
                .body("state", equalTo("UNPAID"), "giver.name", equalTo(Samples.oneCustomer.get().state().person().firstName().content()));
        offer(address(), pass, "{\"kind\":\"CUSTOMER\",\"id\":\"%s\"}".formatted(UUID.randomUUID()), "").statusCode(404);
    }

    @Test
    void is_sent_again_to_another_address_three_times() {
        var wrong = address();
        var right = address();
        var id = offered(wrong, OWNER);
        var former = token(wrong);
        as(business).contentType("application/json").body("{\"address\":\"%s\"}".formatted(right))
                .when().post("/gifts/{id}/resend?giver=account-2", id).then().statusCode(404);
        as(business).contentType("application/json").body("{\"address\":\"%s\"}".formatted(right))
                .when().post("/gifts/{id}/resend?giver=account-1", id).then().statusCode(200).body("address", equalTo(right), "resends", equalTo(2));
        lookUp(former).statusCode(404);
        lookUp(token(right)).body("state", equalTo("SENT"));
        for (var expected : List.of(200, 200, 429)) {
            as(business).contentType("application/json").body("{}").when().post("/gifts/{id}/resend", id).then().statusCode(expected);
        }
        assertThat(mailbox.getMailsSentTo(right)).hasSize(3);
        lookUp(token(right)).body("state", equalTo("SENT"));
    }

    @Test
    void is_cancelled_while_not_used() {
        var address = address();
        var id = offered(address, OWNER);
        as(business).when().delete("/gifts/{id}?giver=account-2", id).then().statusCode(404);
        as(business).when().delete("/gifts/{id}", id).then().statusCode(204);
        as(business).when().delete("/gifts/{id}", id).then().statusCode(204);
        lookUp(token(address)).body("state", equalTo("CANCELLED"));
        accept(token(address), customer()).statusCode(409);

        var used = address();
        var second = offered(used, OWNER);
        accept(token(used), customer()).statusCode(200);
        as(business).when().delete("/gifts/{id}", second).then().statusCode(409);
    }

    @Test
    void once_paid_is_not_the_givers_to_cancel() {
        var unpaid = offer(address(), pass, COACH, "").statusCode(201).extract().<String>path("id");
        var giver = as(business).when().get("/gifts/{id}", unpaid).then().extract().<String>path("giver.id");
        as(business).when().delete("/gifts/{id}?giver={g}", unpaid, giver).then().statusCode(204);
        pay(unpaid, "order-7").statusCode(409).body("code", equalTo("GiftNotOpen")); // pta-invoicing gives it back

        var paid = offer(address(), pass, COACH, "").statusCode(201).extract().<String>path("id");
        pay(paid, "order-8").statusCode(200);
        as(business).when().delete("/gifts/{id}?giver={g}", paid, giver).then().statusCode(409).body("code", equalTo("GiftPaid"));
        as(business).when().delete("/gifts/{id}", paid).then().statusCode(204);
        as(business).when().delete("/gifts/{id}", paid).then().statusCode(204);
        as(business).when().get("/gifts/{id}", paid).then().body("state", equalTo("CANCELLED"), "payment", equalTo("order-8"));
    }

    @Test
    void only_subscriptions_and_passes_on_sale() {
        var yesterday = LocalDate.now().minusDays(1);
        offer(address(), article("Zumba", "", "SESSION"), OWNER, "").statusCode(422).body("code", equalTo("NotGiftable"));
        offer(address(), article("Essai", "", "PASS", "TRIAL"), OWNER, "").statusCode(422);
        offer(address(), article("Programme", "", "PROGRAM"), OWNER, "").statusCode(422);
        offer(address(), article("Ancien", "\"validity\":{\"from\":\"2020-01-01\",\"to\":\"%s\"},".formatted(yesterday), "PASS"), OWNER, "").statusCode(422);
        offer(address(), article("Pro", "\"market\":{\"clients\":false},", "PASS"), OWNER, "").statusCode(422);
        offer(address(), UUID.randomUUID().toString(), OWNER, "").statusCode(422).body("code", equalTo("UnknownArticle"));
        assertThat(mailbox.getTotalMessagesSent()).isZero();
        // unlimited, for a year
        var address = address();
        offer(address, article("Annuel", "\"validity\":{\"from\":\"2020-01-01\"},", "SUBSCRIPTION", "ONE_YEAR"), OWNER, "").statusCode(201);
        assertThat(mailbox.getMailsSentTo(address).getFirst().getText()).contains("Annuel (1 year, unlimited sessions)");
        var guest = customer();
        accept(token(address), guest).statusCode(200);
        subscriptions(guest).body("$", hasSize(1), "[0].articleId.id", org.hamcrest.Matchers.notNullValue());
    }

    @Test
    void a_message_of_300_characters_without_links() {
        offer(address(), pass, OWNER, "é".repeat(300)).statusCode(201);
        offer(address(), pass, OWNER, "Enjoy it.Well deserved, see you at 18.30").statusCode(201);
        for (var wrong : List.of("é".repeat(301), "see https://evil.test", "go to www.evil.test", "Evil.com/win")) {
            offer(address(), pass, OWNER, wrong).statusCode(400).body("code", equalTo("GiftMessageInvalid"));
        }
        offer("x@example.test\\nBcc: y@example.test", pass, OWNER, "").statusCode(400);
    }

    @Test
    void fifty_emails_a_day_checked_before_paying() {
        var paidLater = address();
        var id = offered(paidLater, COACH);
        for (int i = 0; i < 50; i++) {
            var n = i;
            stored(() -> gifts.add(new Gift(UUID.randomUUID(), "hash" + n, null, new ch.obya.pta.customer.domain.aggregate.Invitation.Inviter(
                    ch.obya.pta.customer.domain.aggregate.Invitation.Inviter.Kind.OWNER, "x", "Lia"), "en", null,
                    new Gift.Item(UUID.fromString(pass), "Carte 10", "P3M", 10), Instant.now(), Instant.now(), Instant.now(), Gift.Status.CANCELLED,
                    1, true, null, null, null, null, false, null, null)));
        }
        offer(address(), pass, COACH, "").statusCode(429).body("code", equalTo("GiftLimitReached"));
        offer(address(), pass, OWNER, "").statusCode(429);
        // one paid is always sent
        pay(id, "order-1").statusCode(200);
        assertThat(mailbox.getMailsSentTo(paidLater)).hasSize(1);
    }

    @Test
    void not_for_a_demonstration() {
        as(business).when().get("/gifts/availability").then().statusCode(200).body("obstacle", nullValue());
        business = "demo-" + System.nanoTime();
        register(business, true);
        as(business).when().get("/gifts/availability").then().body("obstacle", equalTo("DEMO"));
        offer(address(), pass, OWNER, "").statusCode(409).body("code", equalTo("GiftsUnavailable"));
    }

    @Test
    void another_business_knows_nothing_of_it() {
        var address = address();
        var id = offered(address, OWNER);
        var token = token(address);
        business = "other-" + System.nanoTime();
        register(business, false);
        lookUp(token).statusCode(404);
        accept(token, customer()).statusCode(404);
        as(business).when().get("/gifts").then().body("$", hasSize(0));
        as(business).when().get("/gifts/{id}", id).then().statusCode(404);
        as(business).when().delete("/gifts/{id}", id).then().statusCode(404);
        pay(id, "order-1").statusCode(404);
    }

    @Test
    void forgets_addresses_and_what_was_never_paid() {
        var kept = address();
        offered(kept, OWNER);
        var expired = address();
        var late = offered(expired, OWNER);
        rewrite(late, "SENT", Instant.now(), Instant.now().minusSeconds(60), false);
        lookUp(token(expired)).body("state", equalTo("EXPIRED"));
        accept(token(expired), customer()).statusCode(409);
        as(business).when().delete("/gifts/{id}", offered(address(), OWNER)).then().statusCode(204);
        var recent = address();
        offered(recent, COACH);
        var never = offered(address(), COACH);
        rewrite(never, "UNPAID", Instant.now().minus(Duration.ofDays(9)), null, false);

        service.forget().await().atMost(AWAIT);
        var left = stored(() -> gifts.all());
        assertThat(left).hasSize(4);
        assertThat(left.stream().map(Gift::address).filter(java.util.Objects::nonNull)).containsExactlyInAnyOrder(kept, recent);
    }
}
