package ch.obya.pta.customer;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.testcontainers.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.yaml.snakeyaml.Yaml;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.github.microcks.testcontainers.model.TestRequest;
import io.github.microcks.testcontainers.model.TestRunnerType;
import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.repository.GiftRepository;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-customer answers what its contract (doc/openapi.yaml) and its examples (doc/examples.yaml) say, so that Microcks,
 * playing it in the other modules' tests, tells them the truth.
 */
@QuarkusTest
@ConnectWireMock
class ContractTest {

    static final String API = "Customer API";
    static final String VERSION = "1.0.0";
    static final Path EXAMPLES = Path.of("doc/examples.yaml");
    static final JsonMapper JSON = JsonMapper.builder().build();

    static final MicrocksContainer MICROCKS = new MicrocksContainer(DockerImageName.parse("microcks/microcks-uber:1.13.2")
            .asCompatibleSubstituteFor("quay.io/microcks/microcks-uber"));

    @TestHTTPResource
    URI service;

    WireMock wiremock;

    /** The examples' gifts and their payments, up to their last digit. */
    static final String GIFT = "0e000000-0000-0000-0000-00000000000";
    static final String PAYMENT = "0d000000-0000-0000-0000-00000000000";

    @Inject
    GiftRepository gifts;
    @Inject
    Tenants tenants;

    /** What the examples buy, as pta-shopping's own examples describe it. */
    @BeforeEach
    void catalogue() {
        sells("50000000-0000-0000-0000-000000000001", "SUBSCRIPTION", "ONE_YEAR", "");
        sells("50000000-0000-0000-0000-000000000003", "SUBSCRIPTION", "ONE_MONTH", "");
        wiremock.register(get(urlPathEqualTo("/articles/50000000-0000-0000-0000-000000000005")).willReturn(okJson("""
                {"id":{"id":"50000000-0000-0000-0000-000000000005"},"name":{"content":"Trial week"},"profile":[{"name":"SUBSCRIPTION"},{"name":"ONE_WEEK"},{"name":"TRIAL"}]}""")));
        wiremock.register(get(urlPathEqualTo("/tenants/" + Tenancy.FRANCOIS)).willReturn(okJson("""
                {"id":"francois-marques","name":"François Marques","demo":false,"currency":"CHF",
                 "hosts":[{"host":"francois.example.test","portal":"WWW"}],
                 "brand":{"defaultLanguage":"fr","languages":["fr","en"],"contact":{"email":"hello@francois.test"}}}""")));
        sells("50000000-0000-0000-0000-000000000004", "PASS", "ONE_YEAR", ",\"quota\":{\"min\":0,\"max\":10}");
    }

    private void sells(String article, String kind, String duration, String more) {
        wiremock.register(get(urlPathEqualTo("/articles/" + article)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"Pass"},"profile":[{"name":"%s"},{"name":"%s"}]%s}""".formatted(article, kind, duration, more))));
    }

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
            tenants.run(TenantId.of(Tenancy.FRANCOIS), () -> gifts.remove(id).flatMap(x -> gifts.add(gift))).await().atMost(Duration.ofSeconds(10));
        }
    }

    @BeforeAll
    static void start() throws Exception {
        MICROCKS.withAccessToHost(true).start();
        MICROCKS.importAsMainArtifact(Path.of("doc/openapi.json").toFile());
        MICROCKS.importAsSecondaryArtifact(EXAMPLES.toFile());
        var metadata = Path.of("doc/metadata.yaml");
        if (Files.exists(metadata)) MICROCKS.importAsSecondaryArtifact(metadata.toFile());
        asTheExamplesTell();
    }

    @AfterAll
    static void stop() {
        MICROCKS.stop();
    }

    /** Microcks sends each example's request to the service and checks its answer against the contract. */
    @TestFactory
    Stream<DynamicTest> answers_follow_the_contract() {
        return operations().keySet().stream().map(operation -> DynamicTest.dynamicTest(operation, () -> {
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
                    var mock = call(MICROCKS.getRestMockEndpoint(API, VERSION), operation.getKey(), example.getValue());
                    var real = call(service.toString().replaceAll("/$", ""), operation.getKey(), example.getValue());
                    assertThat(real.statusCode()).isEqualTo(mock.statusCode());
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    assertThat(holds(answered, said)).as("answered %s, the example says %s", answered, said).isTrue();
                })));
    }

    /** Microcks remembers what was asked from it only: Alice holds the unlimited pass, her gifts were paid, cancelled or used. */
    private static void asTheExamplesTell() {
        var microcks = MICROCKS.getRestMockEndpoint(API, VERSION);
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FRANCOIS).contentType("application/json")
                .body("{\"articleId\":\"50000000-0000-0000-0000-000000000001\"}")
                .put(microcks + "/customers/20000000-0000-0000-0000-00000000000a/purchases/former").then().statusCode(200);
        for (var n : List.of(2, 4)) {
            RestAssured.given().header("X-PTA-Tenant", Tenancy.FRANCOIS).put(microcks + "/gifts/" + GIFT + n + "/payment/" + PAYMENT + n).then().statusCode(200);
        }
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FRANCOIS).delete(microcks + "/gifts/" + GIFT + 3).then().statusCode(204);
        RestAssured.given().header("X-PTA-Tenant", Tenancy.FRANCOIS).contentType("application/json")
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
