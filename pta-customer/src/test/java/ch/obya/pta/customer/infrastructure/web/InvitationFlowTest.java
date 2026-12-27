package ch.obya.pta.customer.infrastructure.web;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import tools.jackson.databind.ObjectMapper;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ValidatableResponse;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.EmailAddress;
import ch.obya.pta.customer.domain.vo.InvitationSettings;

import static ch.obya.pta.customer.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.serverError;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

/** Invitations by e-mail and what their links give. A business of its own per test; pta-shopping, pta-tenant stubbed. */
@QuarkusTest
@ConnectWireMock
class InvitationFlowTest {

    static final Duration AWAIT = Duration.ofSeconds(10);
    static final String OWNER = "{\"kind\":\"OWNER\",\"id\":\"account-1\",\"name\":\"Lia\"}";
    static final String COACH = "{\"kind\":\"COACH\",\"id\":\"account-2\",\"name\":\"Marco\"}";

    WireMock wiremock;

    @Inject
    MockMailbox mailbox;
    @Inject
    CustomerRepository customers;
    @Inject
    InvitationRepository invitations;
    @Inject
    ObjectMapper json;
    @Inject
    Tenants tenants;

    String business;
    String zumba;

    @BeforeEach
    void business() {
        mailbox.clear();
        business = "studio-" + System.nanoTime();
        register(business, false);
        zumba = article("Zumba", "SESSION");
    }

    private void register(String slug, boolean demo) {
        wiremock.register(get(urlPathEqualTo("/tenants/" + slug)).willReturn(okJson("""
                {"id":"%1$s","name":"Studio \\"Été\\", Lausanne","demo":%2$s,"currency":"CHF",
                 "hosts":[{"host":"office.example.test","portal":"BACKOFFICE"},{"host":"%1$s.example.test","portal":"WWW"}],
                 "brand":{"defaultLanguage":"fr","languages":["fr","de"],"contact":{"email":"hello@studio.test"}}}"""
                .formatted(slug, demo))));
    }

    private String article(String name, String tag) {
        var id = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + id)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"%s"},"profile":[{"name":"%s"}]}""".formatted(id, name, tag))));
        return id;
    }

    private ValidatableResponse settings(boolean clients, int perYear, String... sessions) {
        return as(business).contentType("application/json").body("""
                {"sessions":[%s],"clientsMayInvite":%s,"perClientPerYear":%d}""".formatted(
                        String.join(",", List.of(sessions).stream().map(s -> '"' + s + '"').toList()), clients, perYear))
                .when().put("/invitation-settings").then();
    }

    private String customer(String email) {
        var customer = Samples.oneCustomer.get();
        customer.modify().reconnect(new EmailAddress(email), null).done();
        tenants.run(TenantId.of(business), () -> customers.save(customer)).await().atMost(AWAIT);
        return customer.id().id().toString();
    }

    private static String address() {
        return "guest.%d@example.test".formatted(System.nanoTime());
    }

    private static String client(String id) {
        return "{\"kind\":\"CUSTOMER\",\"id\":\"%s\"}".formatted(id);
    }

    private ValidatableResponse invite(String address, String inviter) {
        return as(business).contentType("application/json")
                .body("{\"address\":\"%s\",\"language\":\"de\",\"inviter\":%s}".formatted(address, inviter))
                .when().post("/invitations").then();
    }

    /** The token of the last link sent to the address. */
    private String token(String address) {
        var link = Pattern.compile("https://" + business + "\\.example\\.test/invitation#([A-Za-z0-9_-]{43})\\b");
        var match = link.matcher(mailbox.getMailsSentTo(address).getLast().getText());
        assertThat(match.find()).isTrue();
        return match.group(1);
    }

    private ValidatableResponse lookUp(String token) {
        return as(business).contentType("application/json").body("{\"token\":\"%s\"}".formatted(token))
                .when().post("/invitations/lookup").then();
    }

    private ValidatableResponse accept(String token, String customer, String session, boolean registering) {
        return as(business).contentType("application/json").body("""
                {"token":"%s","customer":"%s","session":"%s","registering":%s}""".formatted(token, customer, session, registering))
                .when().post("/invitations/acceptance").then();
    }

    private ValidatableResponse passes(String customer) {
        return as(business).when().get("/customers/{id}/subscriptions", customer).then().statusCode(200);
    }

    private <T> T stored(java.util.function.Supplier<io.smallrye.mutiny.Uni<T>> work) {
        return tenants.run(TenantId.of(business), work).await().atMost(AWAIT);
    }

    @Test
    void a_link_gives_one_new_client_one_session() {
        settings(false, 5, zumba).statusCode(200).body("obstacle", nullValue());
        var address = address();
        invite(address.toUpperCase(), OWNER).statusCode(201).body("state", equalTo("SENT"), "address", equalTo(address), "language", equalTo("de"));

        var mail = mailbox.getMailsSentTo(address).getFirst();
        assertThat(mail.getFrom()).startsWith("Studio").endsWith("<no-reply@localhost>").doesNotContain("\"", ",");
        assertThat(mail.getReplyTo()).isEqualTo("hello@studio.test");
        assertThat(mail.getSubject()).contains("Lia lädt Sie zu Studio");
        assertThat(mail.getHtml()).contains("Konto erstellen", "Studio &quot;Été&quot;", "/invitation#" + token(address)).doesNotContain("{");

        var token = token(address);
        lookUp(token).statusCode(200).body("state", equalTo("SENT"), "inviter", equalTo("Lia"), "language", equalTo("de"), "sessions", contains(zumba));

        // with another address than the invited one
        var guest = customer(address());
        accept(token, guest, zumba, true).statusCode(200).body("state", equalTo("USED"), "passGiven", equalTo(true));
        accept(token, guest, zumba, false).statusCode(200);
        passes(guest).body("$", hasSize(1), "[0].offered", equalTo(true), "[0].articleId.id", equalTo(zumba));

        accept(token, customer(address()), zumba, true).statusCode(409).body("code", equalTo("InvitationNotOpen"));
        lookUp(token).statusCode(200).body("state", equalTo("USED"), "sessions", hasSize(0));
        as(business).when().get("/invitations").then().statusCode(200)
                .body("$", hasSize(1), "[0].customer", equalTo(guest), "[0].state", equalTo("USED"));
    }

    @Test
    void two_at_once_give_one_pass() {
        settings(false, 5, zumba);
        var address = address();
        invite(address, OWNER).statusCode(201);
        var token = token(address);
        var one = customer(address());
        var two = customer(address());
        var answers = List.of(one, two).stream()
                .map(c -> CompletableFuture.supplyAsync(() -> accept(token, c, zumba, true).extract().statusCode())).toList()
                .stream().map(CompletableFuture::join).sorted().toList();
        assertThat(answers).containsExactly(200, 409);
        assertThat(passes(one).extract().jsonPath().getList("$").size() + passes(two).extract().jsonPath().getList("$").size()).isEqualTo(1);
    }

    @Test
    void is_for_who_registers_now() {
        settings(false, 5, zumba);
        var address = address();
        invite(address, OWNER).statusCode(201);
        accept(token(address), customer(address()), zumba, false).statusCode(409).body("code", equalTo("InvitationForNewClients"));
        accept(token(address), customer(address()), article("Yoga", "SESSION"), true).statusCode(422).body("code", equalTo("SessionNotOffered"));
        lookUp(token(address)).body("state", equalTo("SENT"));
    }

    @Test
    void what_was_interrupted_is_finished_once() {
        settings(false, 5, zumba);
        var address = address();
        invite(address, OWNER).statusCode(201);
        var token = token(address);
        var guest = customer(address());
        wiremock.register(get(urlPathEqualTo("/articles/" + zumba)).willReturn(serverError()));
        accept(token, guest, zumba, true).statusCode(502);
        // the link is theirs already
        accept(token, customer(address()), zumba, true).statusCode(409);
        passes(guest).body("$", hasSize(0));

        wiremock.register(get(urlPathEqualTo("/articles/" + zumba)).willReturn(okJson("""
                {"name":{"content":"Zumba"},"profile":[{"name":"SESSION"}]}""")));
        accept(token, guest, zumba, false).statusCode(200).body("passGiven", equalTo(true));

        // interrupted after the pass was given, before it was written down
        var id = stored(() -> invitations.all()).getFirst().id();
        stored(() -> invitations.change(id, i -> new Invitation(i.id(), i.tokenHash(), i.addressKey(), i.address(), i.inviter(),
                i.language(), i.sessions(), i.sentAt(), i.expiresAt(), i.status(), i.usedBy(), i.usedAt(), i.session(), false)));
        accept(token, guest, zumba, false).statusCode(200).body("passGiven", equalTo(true));
        passes(guest).body("$", hasSize(1));
    }

    @Test
    void the_team_sends_another_link_which_cancels_the_former() {
        settings(false, 5, zumba);
        var address = address();
        invite(address, OWNER).statusCode(201);
        var former = token(address);
        invite(address, COACH).statusCode(201);
        lookUp(former).body("state", equalTo("CANCELLED"));
        lookUp(token(address)).body("state", equalTo("SENT"), "inviter", equalTo("Marco"));
        accept(former, customer(address()), zumba, true).statusCode(409);

        // one's own only, when asked so
        as(business).when().get("/invitations?inviter=account-2").then().body("$", hasSize(1));
        var id = as(business).when().get("/invitations").then().body("$", hasSize(2)).extract().<String>path("find { it.state == 'SENT' }.id");
        as(business).when().delete("/invitations/{id}?inviter=account-1", id).then().statusCode(404);
        as(business).when().delete("/invitations/{id}", id).then().statusCode(204);
        lookUp(token(address)).body("state", equalTo("CANCELLED"));
    }

    @Test
    void clients_invite_when_let_a_few_times_and_nobody_twice() {
        settings(false, 2, zumba);
        var alice = customer(address());
        invite(address(), client(alice)).statusCode(403).body("code", equalTo("ClientsMayNotInvite"));
        settings(true, 2, zumba);
        as(business).when().get("/invitations/left/{id}", alice).then().body("left", equalTo(2));

        var invited = address();
        invite(invited, client(alice)).statusCode(201).body("inviter.name", equalTo(Samples.oneCustomer.get().state().person().firstName().content()));
        // the same answer for one invited before and for a client: which one is not told
        var bob = customer("Bob.%d@example.test".formatted(System.nanoTime()));
        var known = as(business).when().get("/customers/{id}", bob).then().extract().asString();
        var bobs = Pattern.compile("Bob\\.\\d+@example\\.test").matcher(known);
        assertThat(bobs.find()).isTrue();
        invite(invited, client(bob)).statusCode(409).body("code", equalTo("AddressNotInvitable"));
        invite(bobs.group().toLowerCase(), client(alice)).statusCode(409).body("code", equalTo("AddressNotInvitable"));
        invite(bobs.group(), OWNER).statusCode(409).body("code", equalTo("AlreadyClient"));

        invite(address(), client(alice)).statusCode(201);
        as(business).when().get("/invitations/left/{id}", alice).then().body("left", equalTo(0));
        invite(address(), client(alice)).statusCode(429).body("code", equalTo("InvitationLimitReached"));
        invite(address(), client(UUID.randomUUID().toString())).statusCode(404);
        // the team may send again to whom a client invited
        invite(invited, OWNER).statusCode(201);
    }

    @Test
    void coaches_and_staff_invite_a_few_people_a_year_the_owner_as_many_as_they_like() {
        as(business).contentType("application/json").body("""
                {"sessions":["%s"],"clientsMayInvite":false,"perClientPerYear":5,"perCoachPerYear":2,"perStaffPerYear":1}""".formatted(zumba))
                .when().put("/invitation-settings").then().statusCode(200).body("perCoachPerYear", equalTo(2), "perStaffPerYear", equalTo(1));
        left("COACH", "account-2").body("left", equalTo(2));
        var first = address();
        invite(first, COACH).statusCode(201);
        invite(address(), COACH).statusCode(201);
        left("COACH", "account-2").body("left", equalTo(0));
        invite(address(), COACH).statusCode(429).body("code", equalTo("InvitationLimitReached"));
        // another link to the same person does not count again
        invite(first, COACH).statusCode(201);

        // another coach has their own; the same account inviting as staff, the staff's
        left("COACH", "account-3").body("left", equalTo(2));
        invite(address(), COACH.replace("COACH", "STAFF")).statusCode(201);
        invite(address(), COACH.replace("COACH", "STAFF")).statusCode(429);
        left("STAFF", "account-2").body("left", equalTo(0));

        for (int i = 0; i < 6; i++) invite(address(), OWNER).statusCode(201);
        left("OWNER", "account-1").body("left", nullValue());
    }

    @Test
    void settings_from_before_coaches_and_staff_had_a_limit_give_them_the_usual_one() {
        // read by the storage's own mapper: the settings as they were stored
        var before = json.readValue("{\"sessions\":[\"%s\"],\"clientsMayInvite\":true,\"perClientPerYear\":3}".formatted(zumba), InvitationSettings.class);
        stored(() -> invitations.save(before));
        as(business).when().get("/invitation-settings").then().statusCode(200)
                .body("perClientPerYear", equalTo(3), "perCoachPerYear", equalTo(5), "perStaffPerYear", equalTo(5));
        settings(true, 3, zumba).statusCode(200).body("perStaffPerYear", equalTo(5));
    }

    private ValidatableResponse left(String kind, String account) {
        return as(business).when().get("/invitations/left?kind={kind}&inviter={account}", kind, account).then().statusCode(200);
    }

    @Test
    void a_cancelled_invitation_leaves_the_address_to_others() {
        settings(true, 5, zumba);
        var alice = customer(address());
        var bob = customer(address());
        var address = address();
        cancel(invite(address, OWNER));
        // known by its hash too, once the address is erased
        invitations.forgetAddresses(Instant.now()).await().atMost(AWAIT);

        cancel(invite(address, client(alice)).statusCode(201));
        // but a client writes to someone once
        invite(address, client(alice)).statusCode(409).body("code", equalTo("AddressNotInvitable"));
        invite(address, client(bob)).statusCode(201);
        invite(address, client(customer(address()))).statusCode(409).body("code", equalTo("AddressNotInvitable"));

        // used by someone who registered with another address, then nobody's to invite again
        accept(token(address), customer(address()), zumba, true).statusCode(200);
        invite(address, client(customer(address()))).statusCode(409);
    }

    private void cancel(ValidatableResponse sent) {
        as(business).when().delete("/invitations/{id}", sent.extract().<String>path("id")).then().statusCode(204);
    }

    @Test
    void two_sent_at_once_to_an_address_give_one_link() {
        settings(true, 5, zumba);
        var address = address();
        var inviters = List.of(customer(address()), customer(address()), customer(address()));
        var answers = inviters.stream()
                .map(c -> CompletableFuture.supplyAsync(() -> invite(address, client(c)).extract().statusCode())).toList()
                .stream().map(CompletableFuture::join).sorted().toList();
        assertThat(answers).containsExactly(201, 409, 409);
        assertThat(mailbox.getMailsSentTo(address)).hasSize(1);
    }

    @Test
    void not_possible_without_a_session_nor_for_a_demonstration() {
        as(business).when().get("/invitation-settings").then().statusCode(200)
                .body("obstacle", equalTo("NO_SESSION"), "clientsMayInvite", equalTo(false), "perClientPerYear", equalTo(5));
        invite(address(), OWNER).statusCode(409).body("code", equalTo("InvitationsUnavailable"));
        settings(false, 5, article("Carte", "PASS")).statusCode(422).body("code", equalTo("NotASession"));
        settings(false, 0, zumba).statusCode(400);

        business = "demo-" + System.nanoTime();
        register(business, true);
        settings(false, 5, zumba).body("obstacle", equalTo("DEMO"));
        invite(address(), OWNER).statusCode(409);
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }

    @Test
    void only_addresses() {
        settings(false, 5, zumba);
        for (var wrong : List.of("", "guest", "a@b", "x@example.test, y@example.test", "x@example.test\\nBcc: y@example.test")) {
            invite(wrong, OWNER).statusCode(400);
        }
        invite("guest+%d@example.test".formatted(System.nanoTime()), OWNER).statusCode(201);
    }

    @Test
    void another_business_knows_nothing_of_it() {
        settings(false, 5, zumba);
        var address = address();
        invite(address, OWNER).statusCode(201);
        var token = token(address);
        business = "other-" + System.nanoTime();
        register(business, false);
        lookUp(token).statusCode(404);
        as(business).when().get("/invitations").then().body("$", hasSize(0));
        as(business).when().get("/invitation-settings").then().body("obstacle", equalTo("NO_SESSION"));
    }

    @Test
    void forgets_the_address_once_the_link_no_longer_works() {
        settings(true, 5, zumba);
        var kept = address();
        var gone = address();
        var expired = address();
        for (var a : List.of(kept, gone, expired)) invite(a, OWNER).statusCode(201);
        var lost = token(expired);
        stored(() -> invitations.all()).forEach(i -> {
            if (gone.equals(i.address())) stored(() -> invitations.change(i.id(), Invitation::cancel));
            if (expired.equals(i.address())) stored(() -> invitations.change(i.id(), x -> new Invitation(x.id(), x.tokenHash(),
                    x.addressKey(), x.address(), x.inviter(), x.language(), x.sessions(), x.sentAt(), Instant.parse("2026-01-01T00:00:00Z"),
                    x.status(), null, null, null, false)));
        });
        lookUp(lost).body("state", equalTo("EXPIRED"));
        invitations.forgetAddresses(Instant.now()).await().atMost(AWAIT);
        assertThat(stored(() -> invitations.all()).stream().map(Invitation::address).filter(java.util.Objects::nonNull)).containsExactly(kept);
        // still known as invited
        invite(expired, client(customer(address()))).statusCode(409);
        invite(gone, client(customer(address()))).statusCode(201);
        invite(expired, OWNER).statusCode(201);
    }
}
