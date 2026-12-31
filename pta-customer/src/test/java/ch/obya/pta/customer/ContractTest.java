package ch.obya.pta.customer;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.testcontainers.Testcontainers;
import org.yaml.snakeyaml.Yaml;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.github.microcks.testcontainers.model.TestRequest;
import io.github.microcks.testcontainers.model.TestRunnerType;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ch.obya.pta.acceptance.MicrocksResource;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.entity.SubscriptionRequest;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.customer.domain.vo.Closure;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.RewardSettings;
import ch.obya.pta.customer.domain.vo.InvitationSettings;
import ch.obya.pta.customer.domain.repository.RewardRepository;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.vo.Person;
import ch.obya.pta.customer.infrastructure.data.postgresql.CustomerDocument;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-customer answers what its contract (doc/openapi.yaml) and its examples (doc/examples.yaml) say, so that Microcks,
 * playing it in the other modules' tests, tells them the truth. What the examples buy and from whom, Microcks plays too,
 * from pta-shopping's and pta-tenant's own examples.
 */
@QuarkusTest
@QuarkusTestResource(MicrocksResource.class)
@TestProfile(ContractTest.AfterTheOthers.class)
class ContractTest {

    /** Its examples buy for the seeded clients, whose passes other tests read: a profile of its own makes it run after them. */
    public static class AfterTheOthers implements QuarkusTestProfile {
    }

    static final String API = "Customer API";
    static final String VERSION = "1.0.0";
    static final Path EXAMPLES = Path.of("doc/examples.yaml");
    static final JsonMapper JSON = JsonMapper.builder().build();

    static final MicrocksContainer MICROCKS = MicrocksResource.MICROCKS;

    @TestHTTPResource
    URI service;

    /** The examples' gifts and their payments, up to their last digit. */
    static final String GIFT = "0e000000-0000-0000-0000-00000000000";
    static final String PAYMENT = "0d000000-0000-0000-0000-00000000000";

    static final String BOB = "20000000-0000-0000-0000-00000000000b";
    static final String HUGO = "20000000-0000-0000-0000-00000000000c";
    static final String CARLA = "20000000-0000-0000-0000-00000000000d";

    @Inject
    GiftRepository gifts;
    @Inject
    CustomerRepository customers;
    @Inject
    Tenants tenants;

    /** Alice's gifts, as the examples tell them; a link's token is the gift's id. */
    @BeforeEach
    void gifts() throws Exception {
        var at = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        for (var one : Map.of(1, Gift.Status.UNPAID, 2, Gift.Status.SENT, 3, Gift.Status.CANCELLED, 4, Gift.Status.USED,
                5, Gift.Status.UNPAID, 6, Gift.Status.SENT, 7, Gift.Status.SENT).entrySet()) {
            var n = one.getKey();
            var id = UUID.fromString(GIFT + n);
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((GIFT + n).getBytes()));
            var paid = one.getValue() == Gift.Status.SENT || one.getValue() == Gift.Status.USED;
            var used = one.getValue() == Gift.Status.USED;
            var gift = new Gift(id, hash, "elena@example.ch", new Invitation.Inviter(Invitation.Inviter.Kind.CUSTOMER, "20000000-0000-0000-0000-00000000000a", "Alice"),
                    "fr", null, new Gift.Item(UUID.fromString("50000000-0000-0000-0000-000000000004"), "10-session group card", "P1Y", 10),
                    at, paid ? at : null, paid ? at.plus(300, ChronoUnit.DAYS) : null, one.getValue(), paid ? 1 : 0, paid, null,
                    paid ? PAYMENT + n : null, used ? UUID.fromString("20000000-0000-0000-0000-000000000005") : null, used ? at : null, used, null, null);
            tenants.run(TenantId.of(Tenancy.FABIEN), () -> gifts.remove(id).flatMap(x -> gifts.add(gift))).await().atMost(Duration.ofSeconds(10));
        }
    }

    /** Hugo, and the session he was offered; Carla, whose card is used up. */
    @BeforeEach
    void hugo_and_carla() {
        var pass = new CustomerDocument.SubscriptionDocument();
        pass.id = "40000000-0000-0000-0000-00000000000c";
        pass.articleId = "10000000-0000-0000-0000-000000000003";
        pass.validFrom = LocalDate.now();
        pass.validTo = LocalDate.now().plusDays(30);
        pass.quotaMin = 0;
        pass.quotaMax = 1;
        pass.credits = 1;
        pass.offered = true;
        save(client(HUGO, "Mr", "Hugo", "Weber", Person.Gender.MALE, "+41791000012"), pass);
        var card = new CustomerDocument.SubscriptionDocument();
        card.id = "40000000-0000-0000-0000-00000000000d";
        card.articleId = "50000000-0000-0000-0000-000000000004";
        card.validFrom = LocalDate.now().minusDays(60);
        card.validTo = LocalDate.now().plusDays(304);
        card.quotaMin = 0;
        card.quotaMax = 10;
        card.credits = 0;
        save(client(CARLA, "Ms", "Carla", "Bianchi", Person.Gender.FEMALE, "+41791000013"), card);
    }

    /** Emma, whose account the business closed; Emil, forgotten since he closed his; Alice's, open again. */
    @BeforeEach
    void emma_and_alice() {
        save(client(EMMA, "Ms", "Emma", "Rossi", Person.Gender.FEMALE, "+41791000015"));
        change(EMMA, Closure.builder().at(Instant.parse("2026-11-02T09:00:00Z")).by(Closure.By.OWNER).cancelled(List.of()).bookingTold(true).trainingTold(true).mailed(true).build());
        var card = new CustomerDocument.SubscriptionDocument();
        card.id = "40000000-0000-0000-0000-000000000010";
        card.articleId = "50000000-0000-0000-0000-000000000004";
        card.validFrom = LocalDate.parse("2022-09-01");
        card.validTo = LocalDate.parse("2023-08-31");
        card.quotaMin = 0;
        card.quotaMax = 10;
        card.credits = 3;
        save(client(EMIL, "Mr", "Emil", "Frei", Person.Gender.MALE, "+41791000016"), card);
        change(EMIL, Closure.builder().at(Instant.parse("2023-06-30T09:00:00Z")).by(Closure.By.CLIENT).build());
        in(() -> customers.change(new CustomerId(UUID.fromString(EMIL)), c -> c.erase(Instant.parse("2025-06-30T09:00:00Z"))));
        change(ALICE, null);
    }

    private void change(String client, Closure closure) {
        in(() -> customers.change(new CustomerId(UUID.fromString(client)), c -> {
            c.restore(closure);
            return c;
        }));
    }

    /** Whether Alice's account is closed, as the example says; here, then in Microcks. */
    private void alice(String example) {
        var microcks = RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).contentType("application/json");
        var here = MICROCKS.getRestMockEndpoint(API, VERSION) + "/customers/" + ALICE + "/closure";
        microcks.delete(here + "?by=OWNER").then().statusCode(204);
        change(ALICE, null);
        var by = List.of("Alice closed her account", "Who Alice is, who closed her account", "Alice was a client too").contains(example) ? "CLIENT"
                : List.of("The business closed Alice's account", "Who Alice is, whose account the business closed").contains(example) ? "OWNER" : null;
        if (by == null) return;
        for (var at : List.of(here, service + "customers/" + ALICE + "/closure")) {
            RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).contentType("application/json").body(Map.of("by", by)).post(at).then().statusCode(200);
        }
    }

    /** Whether who Emma was is erased, as the example says; here, then in Microcks. */
    private void emma(String example) {
        var emma = "/customers/" + EMMA;
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).delete(MICROCKS.getRestMockEndpoint(API, VERSION) + emma + "/closure?by=OWNER").then().statusCode(204);
        if (!example.equals("Nobody knows who Emma was")) return;
        for (var at : List.of(MICROCKS.getRestMockEndpoint(API, VERSION), service.toString().replaceAll("/$", ""))) {
            RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).post(at + emma + "/erasure").then().statusCode(204);
        }
    }

    @Inject
    InvitationRepository invitations;
    @Inject
    RewardRepository rewards;

    private static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    private static final String EMIL = "20000000-0000-0000-0000-000000000010";
    private static final String EMMA = "20000000-0000-0000-0000-00000000000f";
    private static final String JULIEN = "20000000-0000-0000-0000-000000000002";
    private static final String MILA = "20000000-0000-0000-0000-00000000000e";
    private static final UUID HIIT = UUID.fromString("10000000-0000-0000-0000-000000000002");
    private static final UUID BOOTCAMP = UUID.fromString("10000000-0000-0000-0000-000000000003");
    private static final String CARD = "50000000-0000-0000-0000-000000000004";
    private static final List<String> NOTHING_YET = List.of("Mila has nothing yet", "Alice may invite five people", "Alice invited nobody yet", "Alice has a session to choose",
            "Marco invited Julien, who registered", "Marco may invite four more", "Marco's card is on its way");
    private static final String MARCO = "c0000000-0000-0000-0000-000000000002";
    private static final String LEA = "c0000000-0000-0000-0000-000000000001";
    private static final String INVITATION = "0a000000-0000-0000-0000-00000000000";
    private static final String REWARD = "0c000000-0000-0000-0000-00000000000";

    /** What each example says happened before, among friends: invitations, gifts and rewards; here, then in Microcks. */
    private void amongFriends(String example, boolean played) {
        nothingAmongFriends();
        var now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        var gone = example.equals("The sessions offered are no longer in the catalogue") ? List.of(UUID.fromString("10000000-0000-0000-0000-0000000000ff")) : List.of(HIIT, BOOTCAMP);
        in(() -> invitations.save(new InvitationSettings(gone, true, 5, 5, 5)));
        in(() -> rewards.save(new RewardSettings(true, Map.of(UUID.fromString(CARD), 2))));
        if (!example.equals("Mila registers") && !example.equals("Nobody has Mila's e-mail")) {
            var free = new CustomerDocument.SubscriptionDocument();
            free.id = "40000000-0000-0000-0000-00000000000e";
            free.articleId = BOOTCAMP.toString();
            free.validFrom = LocalDate.now();
            free.validTo = LocalDate.now().plusDays(30);
            free.quotaMin = 0;
            free.quotaMax = 1;
            free.credits = 1;
            free.offered = true;
            var mila = client(MILA, "Ms", "Mila", "Novak", Person.Gender.FEMALE, "+41791000014");
            if (example.equals("Mila has the free session she chose")) {
                save(mila, free);
                if (played) play("POST", "/invitations/acceptance", Map.of("token", "invitation-open", "customer", MILA, "session", BOOTCAMP, "registering", true));
            }
            else save(mila);
        }
        // links: the token's hash is kept
        for (var link : Map.of("invitation-open", Invitation.Status.SENT, "invitation-used", Invitation.Status.USED,
                "invitation-expired", Invitation.Status.SENT, "invitation-nothing-left", Invitation.Status.SENT).entrySet()) {
            var sent = link.getKey().endsWith("expired") ? now.minus(31, ChronoUnit.DAYS) : now;
            // from someone else, not to count among Alice's
            invited(UUID.randomUUID(), link.getKey(), "20000000-0000-0000-0000-000000000003", "Alice", null, sent, link.getValue());
        }
        for (var i = 0; i < 5; i++) invited(UUID.randomUUID(), "bob-" + i, BOB, "Bob", null, now, Invitation.Status.USED);
        var cancelled = example.equals("Alice's invitation is cancelled");
        if (cancelled || List.of("Alice's friend has not answered yet", "Alice may invite four more", "Alice cancels her invitation").contains(example)) {
            invited(UUID.fromString(INVITATION + 1), "alice", ALICE, "Alice", "pia@example.ch", now, cancelled ? Invitation.Status.CANCELLED : Invitation.Status.SENT);
            if (played) play("POST", "/invitations", Map.of("address", "pia@example.ch", "language", "en", "inviter", Map.of("kind", "CUSTOMER", "id", ALICE)));
            if (played && cancelled) play("DELETE", "/invitations/" + INVITATION + 1, null);
        }
        coaches(example, played, now);
        offered("8", JULIEN, "Julien", Gift.Status.SENT, null, now);
        offered("a", ALICE, "Alice", Gift.Status.SENT, "Happy birthday!", now);
        if (example.startsWith("Alice's card")) {
            in(() -> gifts.remove(UUID.fromString(GIFT + 1)));
            var kept = example.endsWith("no more") ? Gift.Status.CANCELLED : Gift.Status.UNPAID;
            offered("1", ALICE, "Alice", kept, null, now);
            if (played) play("POST", "/gifts", Map.of("address", "elena@example.ch", "language", "en", "message", "", "article", CARD, "giver", Map.of("kind", "CUSTOMER", "id", ALICE)));
            if (played && kept == Gift.Status.CANCELLED) play("DELETE", "/gifts/" + GIFT + 1, null);
        }
        earned(1, ALICE, now, example.equals("Alice chose her session"));
        earned(2, HUGO, now, false);
        if (played && example.equals("Alice chose her session")) play("POST", "/rewards/" + REWARD + 1 + "/choice", Map.of("client", ALICE, "session", HIIT));
    }

    /** Marco invited Julien, and perhaps Pia; Léa sent all hers; Marco offered a card, and perhaps another. */
    private void coaches(String example, boolean played, Instant now) {
        invitedBy(UUID.fromString(INVITATION.substring(0, 34) + "21"), MARCO, "Marco", "marco-julien", null, "en", now, Invitation.Status.USED);
        for (var i = 0; i < 4; i++) invitedBy(UUID.randomUUID(), LEA, "Léa", "lea-" + i, null, "en", now, Invitation.Status.USED);
        // the address is kept by its hash, which the service makes
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).contentType("application/json")
                .body(Map.of("address", "nina@example.ch", "language", "en", "inviter", Map.of("kind", "COACH", "id", LEA, "name", "Léa")))
                .post(service.toString().replaceAll("/$", "") + "/invitations").then().statusCode(201);
        var nina = in(() -> invitations.sentBy(LEA)).stream().filter(i -> "nina@example.ch".equals(i.address())).findFirst().orElseThrow();
        in(() -> invitations.remove(nina.id()));
        in(() -> invitations.add(new Invitation(UUID.fromString(INVITATION.substring(0, 34) + "31"), nina.tokenHash(), nina.addressKey(), nina.address(), nina.inviter(),
                nina.language(), nina.sessions(), nina.sentAt(), nina.expiresAt(), nina.status(), null, null, null, false)));
        var cancelled = example.equals("Marco's invitation of Pia is cancelled");
        if (cancelled || List.of("Pia has not answered Marco yet", "Marco may invite three more", "Marco cancels Pia's invitation", "Alice cancels her invitation").contains(example)) {
            invitedBy(UUID.fromString(INVITATION.substring(0, 34) + "22"), MARCO, "Marco", "marco-pia", "pia@example.ch", "de", now, cancelled ? Invitation.Status.CANCELLED : Invitation.Status.SENT);
            if (played) play("POST", "/invitations", Map.of("address", "pia@example.ch", "language", "de", "inviter", Map.of("kind", "COACH", "id", MARCO, "name", "Marco")));
            if (played && cancelled) play("DELETE", "/invitations/" + INVITATION.substring(0, 34) + "22", null);
        }
        offeredBy("c", Invitation.Inviter.Kind.COACH, MARCO, "Marco", Gift.Status.SENT, null, now);
        if (example.startsWith("Marco's other card") || example.endsWith("gift is to be paid")) {
            var kept = example.endsWith("no more") ? Gift.Status.CANCELLED : Gift.Status.UNPAID;
            offeredBy("b", Invitation.Inviter.Kind.COACH, MARCO, "Marco", kept, null, now);
            if (played) play("POST", "/gifts", Map.of("address", "elena@example.ch", "language", "en", "message", "", "article", CARD, "giver", Map.of("kind", "COACH", "id", MARCO, "name", "Marco")));
            if (played && kept == Gift.Status.CANCELLED) play("DELETE", "/gifts/" + GIFT + "b", null);
        }
    }

    private void invitedBy(UUID id, String by, String name, String key, String address, String language, Instant at, Invitation.Status status) {
        var used = status == Invitation.Status.USED;
        in(() -> invitations.add(new Invitation(id, hash(key), "key-" + key, address, new Invitation.Inviter(Invitation.Inviter.Kind.COACH, by, name), language,
                List.of(HIIT, BOOTCAMP), at, at.plus(Invitation.VALIDITY), status, used ? UUID.fromString(JULIEN) : null, used ? at : null, used ? HIIT : null, used)));
    }

    private void invited(UUID id, String token, String by, String name, String address, Instant at, Invitation.Status status) {
        var used = status == Invitation.Status.USED;
        in(() -> invitations.add(new Invitation(id, hash(token), "key-" + token, address,
                new Invitation.Inviter(Invitation.Inviter.Kind.CUSTOMER, by, name), "en", List.of(HIIT, BOOTCAMP), at, at.plus(Invitation.VALIDITY), status,
                used ? UUID.fromString("20000000-0000-0000-0000-000000000005") : null, used ? at : null, used ? HIIT : null, used)));
    }

    private void offered(String n, String by, String name, Gift.Status status, String message, Instant at) {
        offeredBy(n, Invitation.Inviter.Kind.CUSTOMER, by, name, status, message, at);
    }

    private void offeredBy(String n, Invitation.Inviter.Kind kind, String by, String name, Gift.Status status, String message, Instant at) {
        var paid = status == Gift.Status.SENT;
        in(() -> gifts.add(new Gift(UUID.fromString(GIFT + n), hash(GIFT + n), "elena@example.ch", new Invitation.Inviter(kind, by, name),
                "en", message, new Gift.Item(UUID.fromString(CARD), "10-session group card", "P1Y", 10), at, paid ? at : null, paid ? at.plus(300, ChronoUnit.DAYS) : null,
                status, paid ? 1 : 0, paid, null, paid ? PAYMENT + n : null, null, null, false, null, null)));
    }

    private void earned(int n, String client, Instant at, boolean chosen) {
        var reward = reward(n, client, at, chosen);
        if (!in(() -> rewards.add(reward))) in(() -> rewards.change(reward.id(), r -> reward));
    }

    private static Reward reward(int n, String client, Instant at, boolean chosen) {
        return new Reward(UUID.fromString(REWARD + n), Reward.Source.INVITATION, UUID.fromString(client),
                UUID.fromString("20000000-0000-0000-0000-000000000005"), Reward.Kind.SESSION, chosen ? HIIT : null, null, 1, List.of(HIIT, BOOTCAMP), at,
                chosen ? Reward.Status.GIVEN : Reward.Status.TO_CHOOSE, chosen ? LocalDate.now() : null, chosen ? LocalDate.now().plusMonths(1).minusDays(1) : null, true, at);
    }

    /** Nothing is left of it: not for the next example, nor for the other tests. */
    @AfterEach
    void nothingAmongFriends() {
        in(() -> invitations.save(InvitationSettings.DEFAULT));
        in(() -> rewards.save(RewardSettings.DEFAULT));
        for (var i : in(() -> invitations.all())) in(() -> invitations.remove(i.id()));
        for (var g : in(() -> gifts.all())) if (!g.id().toString().matches(GIFT + "[1-7]")) in(() -> gifts.remove(g.id()));
        // a reward is never removed: these become nobody's
        for (var n : List.of(1, 2)) {
            var id = UUID.fromString(REWARD + n);
            if (in(() -> rewards.findOne(id)) != null) in(() -> rewards.change(id, r -> reward(n, "0f000000-0000-0000-0000-000000000000", r.earnedAt(), true)));
        }
        for (var c : in(customers::findAll)) {
            if (c.state().emailAddress() != null && "mila@example.ch".equals(c.state().emailAddress().address())) in(() -> customers.remove(c.id()));
        }
    }

    private <T> T in(java.util.function.Supplier<io.smallrye.mutiny.Uni<T>> work) {
        return tenants.run(TenantId.of(Tenancy.FABIEN), work).await().atMost(Duration.ofSeconds(10));
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes()));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Asked from Microcks, for it to remember. */
    private static void play(String method, String path, Map<String, ?> body) {
        var request = RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN);
        if (body != null) request.contentType("application/json").body(body);
        assertThat(request.request(method, MICROCKS.getRestMockEndpoint(API, VERSION) + path).statusCode()).isBetween(200, 299);
    }

    /** Bob, who never bought anything; he may have asked for the monthly pass. */
    private void bob(boolean asked) {
        var bob = client(BOB, "Mr", "Bob", "Keller", Person.Gender.MALE, "+41797654321");
        if (asked) {
            var request = new CustomerDocument.RequestDocument();
            request.id = "0b000000-0000-0000-0000-000000000001";
            request.articleId = "50000000-0000-0000-0000-000000000003";
            request.requestedAt = LocalDate.now().atTime(8, 0).toInstant(ZoneOffset.UTC);
            request.status = SubscriptionRequest.Status.PENDING;
            bob.requests.add(request);
        }
        save(bob);
    }

    /** What each example says Bob asked for already, in pta-customer and in Microcks. */
    private void asTold(String example) {
        var asked = example.equals("Bob waits for the monthly pass he asked for") || example.equals("Bob asks for it no more");
        bob(asked);
        var microcks = RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).contentType("application/json");
        var requests = MICROCKS.getRestMockEndpoint(API, VERSION) + "/customers/" + BOB + "/subscription-requests";
        if (asked) microcks.body("{\"articleId\":\"50000000-0000-0000-0000-000000000003\"}").post(requests).then().statusCode(201);
        else microcks.delete(requests + "/0b000000-0000-0000-0000-000000000001").then().statusCode(200);
    }

    private static CustomerDocument client(String id, String salutation, String first, String last, Person.Gender gender, String phone) {
        var client = new CustomerDocument();
        client.id = id;
        client.salutation = salutation;
        client.firstName = first;
        client.lastName = last;
        client.birth = LocalDate.of(1991, 5, 2);
        client.gender = gender;
        client.streetNo = "Rue du Lac 3";
        client.zip = "1003";
        client.city = "Lausanne";
        client.region = "VD";
        client.country = "CH";
        client.email = first.toLowerCase() + "@example.ch";
        client.phone = phone;
        return client;
    }

    private void save(CustomerDocument client, CustomerDocument.SubscriptionDocument... held) {
        client.subscriptions.addAll(List.of(held));
        tenants.run(TenantId.of(Tenancy.FABIEN), () -> customers.save(client.toDomain())).await().atMost(Duration.ofSeconds(10));
    }

    /** The other tests count the seeded clients only. */
    @AfterEach
    void without_them() {
        change(ALICE, null);
        for (var client : List.of(HUGO, CARLA, EMMA, EMIL)) {
            tenants.run(TenantId.of(Tenancy.FABIEN), () -> customers.remove(new CustomerId(UUID.fromString(client)))).await().atMost(Duration.ofSeconds(10));
        }
    }

    @BeforeAll
    static void start() throws Exception {
        MICROCKS.importAsMainArtifact(Path.of("doc/openapi.json").toFile());
        MICROCKS.importAsSecondaryArtifact(EXAMPLES.toFile());
        var metadata = Path.of("doc/metadata.yaml");
        if (Files.exists(metadata)) MICROCKS.importAsSecondaryArtifact(metadata.toFile());
        asTheExamplesTell();
    }

    /** Microcks sends each example's request to the service and checks its answer against the contract. */
    @TestFactory
    Stream<DynamicTest> answers_follow_the_contract() {
        return operations().keySet().stream().map(operation -> DynamicTest.dynamicTest(operation, () -> {
            bob(operation.startsWith("DELETE"));
            emma_and_alice();
            amongFriends(first(operation), false);
            Testcontainers.exposeHostPorts(service.getPort());
            var result = MICROCKS.testEndpoint(new TestRequest.Builder()
                    .serviceId(API + ":" + VERSION)
                    .runnerType(TestRunnerType.OPEN_API_SCHEMA.name())
                    .testEndpoint("http://host.testcontainers.internal:" + service.getPort())
                    .filteredOperations(java.util.List.of(operation))
                    .timeout(Duration.ofSeconds(10)).build());
            assertThat(result.isSuccess()).as(() -> JSON.writeValueAsString(result.getTestCaseResults())).isTrue();
        }));
    }

    /** The service's own answer holds all that the example says. */
    @TestFactory
    Stream<DynamicTest> examples_are_what_the_service_answers() {
        return operations().entrySet().stream().flatMap(operation -> operation.getValue().entrySet().stream().map(example -> Map.entry(operation.getKey(), example)))
                // what nothing happened to yet comes first: Microcks forgets nothing
                .sorted(java.util.Comparator.comparing(one -> !NOTHING_YET.contains(one.getValue().getKey())))
                .map(one -> {
                    var operation = one.getKey();
                    var example = one.getValue();
                    return DynamicTest.dynamicTest(example.getKey(), () -> {
                    asTold(example.getKey());
                    emma_and_alice();
                    alice(example.getKey());
                    emma(example.getKey());
                    amongFriends(example.getKey(), true);
                    var mock = call(MICROCKS.getRestMockEndpoint(API, VERSION), operation, example.getValue());
                    var real = call(service.toString().replaceAll("/$", ""), operation, example.getValue());
                    assertThat(real.statusCode()).as(real.asString()).isEqualTo(mock.statusCode());
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    if (example.getKey().equals("Bob asks for the monthly pass")) {
                        // each request has its own
                        assertThat(answered.get("id")).isNotNull();
                        ((ObjectNode) said).remove("id");
                    }
                    forget(said, answered, List.of("POST /customers", "POST /invitations", "POST /gifts").contains(operation));
                    assertThat(holds(answered, said)).as("answered %s, the example says %s", answered, said).isTrue();
                    });
                });
    }

    /** What each answer has of its own: the moment, and the id of what was just made. */
    private static void forget(JsonNode said, JsonNode answered, boolean made) {
        for (var one : said.isArray() ? said.valueStream().toList() : List.of(said)) {
            if (!(one instanceof ObjectNode object)) continue;
            for (var moment : List.of("sentAt", "createdAt", "expiresAt", "earnedAt", "chooseBefore", "at", "keptUntil")) {
                if (object.remove(moment) != null && !said.isArray()) assertThat(answered.get(moment)).as(moment).isNotNull();
            }
            if (made && object.remove("id") != null) assertThat(answered.get("id")).isNotNull();
        }
    }

    /** The operation's first example, whose story fits the others. */
    private static String first(String operation) {
        return operations().get(operation).keySet().iterator().next();
    }

    /** Microcks remembers what was asked from it only: Alice holds the unlimited pass, her gifts were paid, cancelled or used. */
    private static void asTheExamplesTell() {
        var microcks = MICROCKS.getRestMockEndpoint(API, VERSION);
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).contentType("application/json")
                .body("{\"articleId\":\"50000000-0000-0000-0000-000000000001\"}")
                .put(microcks + "/customers/20000000-0000-0000-0000-00000000000a/purchases/former").then().statusCode(200);
        for (var n : List.of(2, 4)) {
            RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).put(microcks + "/gifts/" + GIFT + n + "/payment/" + PAYMENT + n).then().statusCode(200);
        }
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).delete(microcks + "/gifts/" + GIFT + 3).then().statusCode(204);
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FABIEN).contentType("application/json")
                .body(Map.of("token", GIFT + 4, "customer", "20000000-0000-0000-0000-000000000005"))
                .post(microcks + "/gifts/acceptance").then().statusCode(200);
    }

    private static Response call(String base, String operation, Example example) {
        var method = operation.substring(0, operation.indexOf(' '));
        var path = operation.substring(operation.indexOf(' ') + 1);
        var query = new HashMap<String, String>();
        for (var p : example.parameters().entrySet()) {
            if (path.contains("{" + p.getKey() + "}")) path = path.replace("{" + p.getKey() + "}", p.getValue());
            else query.put(p.getKey(), p.getValue());
        }
        var request = RestAssured.given().headers(example.headers()).queryParams(query);
        if (example.body() != null) request.contentType("application/json").body(JSON.writeValueAsString(example.body()));
        return request.request(method, base + path);
    }

    /** Whether {@code answer} has every value of {@code example}: an example may leave some out; in a list, in any order. */
    private static boolean holds(JsonNode answer, JsonNode example) {
        if (answer == null) return false;
        if (example.isObject()) return example.properties().stream().allMatch(p -> holds(answer.get(p.getKey()), p.getValue()));
        if (example.isArray()) return answer.isArray() && (!example.isEmpty() || answer.isEmpty())
                && example.valueStream().allMatch(e -> answer.valueStream().anyMatch(a -> holds(a, e)));
        return example.isNumber() ? answer.isNumber() && answer.doubleValue() == example.doubleValue() : answer.equals(example);
    }

    private record Example(Map<String, String> parameters, Map<String, String> headers, Object body) {
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Map<String, Example>> operations() {
        try {
            var file = (Map<String, Object>) new Yaml().load(Files.readString(EXAMPLES));
            var all = new java.util.LinkedHashMap<String, Map<String, Example>>();
            ((Map<String, Map<String, Map<String, Object>>>) file.get("operations")).forEach((operation, examples) -> {
                var read = new java.util.LinkedHashMap<String, Example>();
                examples.forEach((name, example) -> {
                    var request = (Map<String, Map<String, String>>) example.get("request");
                    read.put(name, new Example(request.getOrDefault("parameters", Map.of()), request.getOrDefault("headers", Map.of()),
                            request.get("body")));
                });
                all.put(operation, read);
            });
            return all;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
