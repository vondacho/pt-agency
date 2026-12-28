package ch.obya.pta.training;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.testcontainers.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.yaml.snakeyaml.Yaml;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.github.microcks.testcontainers.model.TestRequest;
import io.github.microcks.testcontainers.model.TestRunnerType;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.smallrye.mutiny.Uni;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.training.application.AnamnesisRepository;
import ch.obya.pta.training.application.PackRepository;
import ch.obya.pta.training.domain.Anamnesis;
import ch.obya.pta.training.domain.Pack;
import ch.obya.pta.training.domain.Vocabulary;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-training answers what its contract (doc/openapi.yaml) and its examples (doc/examples.yaml) say, so that Microcks,
 * playing it in the other modules' tests, tells them the truth.
 */
@QuarkusTest
class ContractTest {

    static final String API = "Training API";
    static final String VERSION = "1.0.0";
    static final Path EXAMPLES = Path.of("doc/examples.yaml");
    static final JsonMapper JSON = JsonMapper.builder().build();

    static final MicrocksContainer MICROCKS = new MicrocksContainer(DockerImageName.parse("microcks/microcks-uber:1.13.2")
            .asCompatibleSubstituteFor("quay.io/microcks/microcks-uber"));

    @TestHTTPResource
    URI service;

    @BeforeAll
    static void start() throws Exception {
        MICROCKS.withAccessToHost(true).start();
        MICROCKS.importAsMainArtifact(Path.of("doc/openapi.json").toFile());
        MICROCKS.importAsSecondaryArtifact(EXAMPLES.toFile());
        var metadata = Path.of("doc/metadata.yaml");
        if (Files.exists(metadata)) MICROCKS.importAsSecondaryArtifact(metadata.toFile());
    }

    @AfterAll
    static void stop() {
        MICROCKS.stop();
    }

    @Inject
    PackRepository packs;

    @Inject
    Tenants tenants;

    private static final UUID EMPTIED = UUID.fromString("73000000-0000-0000-0000-000000000012");

    /** Emptied before it was refused to: a pack on offer keeps its exercises now, so it is written as it was then. */
    @BeforeEach
    void a_pack_with_nothing_left() {
        in_lucias(() -> packs.save(new Pack(EMPTIED, Map.of("en", "Emptied"), Map.of(), List.of(UUID.randomUUID()),
                new BigDecimal("19.00"), "CHF", Pack.Status.PUBLISHED, Instant.now())));
    }

    @AfterEach
    void is_gone() {
        in_lucias(() -> packs.remove(EMPTIED));
    }

    @Inject
    AnamnesisRepository profiles;

    private static final String CLIENT = "20000000-0000-0000-0000-0000000000";
    private static final UUID ALICE = UUID.fromString(CLIENT + "0a");
    private static final UUID BOB = UUID.fromString(CLIENT + "0b");
    private static final UUID CARLA = UUID.fromString(CLIENT + "0d");
    private static final UUID JULIEN = UUID.fromString(CLIENT + "02");

    /** Alice's profile, reviewed, and Julien's, which waits; Bob and Carla have none. */
    private void profiles_as_told() {
        no_profiles();
        in_fabiens(() -> profiles.add(profile(ALICE, 1, Vocabulary.Goal.STRENGTH, Vocabulary.Level.INTERMEDIATE, 3, 60, Set.of(Vocabulary.Equipment.MAT), "I sit all day.", null)));
        in_fabiens(() -> profiles.add(profile(ALICE, 2, Vocabulary.Goal.STRENGTH, Vocabulary.Level.INTERMEDIATE, 3, 40, Set.of(Vocabulary.Equipment.MAT), "I sit all day.",
                new Anamnesis.Review("fabien", Instant.parse("2026-12-03T09:00:00Z"), "Weak lower back: start slowly."))));
        in_fabiens(() -> profiles.add(profile(JULIEN, 1, Vocabulary.Goal.CARDIO, Vocabulary.Level.BEGINNER, 2, 60, Set.of(), null, null)));
    }

    /** The other tests have their own. */
    @AfterEach
    void no_profiles() {
        for (var client : List.of(ALICE, BOB, CARLA, JULIEN)) in_fabiens(() -> profiles.erase(client));
    }

    private static Anamnesis profile(UUID client, int version, Vocabulary.Goal goal, Vocabulary.Level level, int weekly, int minutes,
                                     Set<Vocabulary.Equipment> equipment, String notes, Anamnesis.Review review) {
        var at = Instant.parse("2026-12-01T18:00:00Z");
        var no = Stream.of(Anamnesis.Question.values()).collect(java.util.stream.Collectors.toMap(q -> q, q -> false));
        return new Anamnesis(client, version, Set.of(goal), level, weekly, minutes, equipment, Set.of(), null, no, null, notes,
                new Anamnesis.Consent(at, Anamnesis.CONSENT_TEXT), at, review);
    }

    private <T> void in_fabiens(Supplier<Uni<T>> work) {
        tenants.run(TenantId.of("fabien-gerard"), work).await().atMost(Duration.ofSeconds(10));
    }

    private <T> void in_lucias(Supplier<Uni<T>> work) {
        tenants.run(TenantId.of("lucia-nunez"), work).await().atMost(Duration.ofSeconds(10));
    }

    /** Microcks sends each example's request to the service and checks its answer against the contract. */
    @TestFactory
    Stream<DynamicTest> answers_follow_the_contract() {
        return operations().keySet().stream().map(operation -> DynamicTest.dynamicTest(operation, () -> {
            profiles_as_told();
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
                    granted(MICROCKS.getRestMockEndpoint(API, VERSION));
                    granted(service.toString().replaceAll("/$", ""));
                    sold();
                    profiles_as_told();
                    var mock = call(MICROCKS.getRestMockEndpoint(API, VERSION), operation.getKey(), example.getValue());
                    var real = call(service.toString().replaceAll("/$", ""), operation.getKey(), example.getValue());
                    assertThat(real.statusCode()).isEqualTo(mock.statusCode());
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    if (example.getKey().equals("Bob sends his answers")) assertThat(((ObjectNode) said).remove("submittedAt")).isNotNull();
                    if (example.getKey().equals("Hugo bought Strength basics")) assertThat(((ObjectNode) said.get(0)).remove("at")).isNotNull();
                    assertThat(holds(answered, said)).as("answered %s, the example says %s", answered, said).isTrue();
                })));
    }

    /** The studio of the examples holds Lucia's pack: granted once, here as in Microcks. */
    private static void granted(String base) {
        RestAssured.given().header("X-PTA-Tenant", "beta-studio").contentType("application/json")
                .body("{\"pack\":\"73000000-0000-0000-0000-000000000011\",\"order\":\"0d000000-0000-0000-0000-000000000001\"}")
                .post(base + "/licences").then().statusCode(200);
    }

    /** Hugo's pack, paid once however often it is told. */
    private void sold() {
        RestAssured.given().header("X-PTA-Tenant", "fabien-gerard").contentType("application/json")
                .body("{\"customer\":\"" + CLIENT + "0c\",\"order\":\"0d000000-0000-0000-0000-000000000004\"}")
                .post(service.toString().replaceAll("/$", "") + "/packs/73000000-0000-0000-0000-000000000001/sold").then().statusCode(200);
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
