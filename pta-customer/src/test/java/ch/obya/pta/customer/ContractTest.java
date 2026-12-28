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
import ch.obya.pta.customer.domain.vo.CustomerId;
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
        for (var client : List.of(HUGO, CARLA)) {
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
        return operations().entrySet().stream().flatMap(operation -> operation.getValue().entrySet().stream()
                .map(example -> DynamicTest.dynamicTest(example.getKey(), () -> {
                    asTold(example.getKey());
                    var mock = call(MICROCKS.getRestMockEndpoint(API, VERSION), operation.getKey(), example.getValue());
                    var real = call(service.toString().replaceAll("/$", ""), operation.getKey(), example.getValue());
                    assertThat(real.statusCode()).isEqualTo(mock.statusCode());
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    if (example.getKey().equals("Bob asks for the monthly pass")) {
                        // each request has its own
                        assertThat(answered.get("id")).isNotNull();
                        ((ObjectNode) said).remove("id");
                    }
                    assertThat(holds(answered, said)).as("answered %s, the example says %s", answered, said).isTrue();
                })));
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
