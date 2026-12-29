package ch.obya.pta.training;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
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
import io.vertx.mutiny.sqlclient.Pool;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.training.application.AdoptionRepository;
import ch.obya.pta.training.application.AnamnesisRepository;
import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.application.PackRepository;
import ch.obya.pta.training.application.ProgramRepository;
import ch.obya.pta.training.domain.Adoption;
import ch.obya.pta.training.domain.Anamnesis;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Pack;
import ch.obya.pta.training.domain.Picture;
import ch.obya.pta.training.domain.Program;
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
    private static final UUID HUGO = UUID.fromString(CLIENT + "0c");
    private static final UUID JULIEN = UUID.fromString(CLIENT + "02");

    /** Alice's profile, reviewed; Hugo's and Julien's, which wait; Bob and Carla have none. */
    private void profiles_as_told() {
        no_profiles();
        in_fabiens(() -> profiles.add(profile(ALICE, 1, Vocabulary.Goal.STRENGTH, Vocabulary.Level.INTERMEDIATE, 3, 60, Set.of(Vocabulary.Equipment.MAT), "I sit all day.", null)));
        in_fabiens(() -> profiles.add(profile(ALICE, 2, Vocabulary.Goal.STRENGTH, Vocabulary.Level.INTERMEDIATE, 3, 40, Set.of(Vocabulary.Equipment.MAT), "I sit all day.",
                new Anamnesis.Review("fabien", Instant.parse("2026-12-03T09:00:00Z"), "Weak lower back: start slowly."))));
        in_fabiens(() -> profiles.add(profile(JULIEN, 1, Vocabulary.Goal.CARDIO, Vocabulary.Level.BEGINNER, 2, 60, Set.of(), null, null)));
        var at = Instant.parse("2026-11-30T18:00:00Z");
        var health = Stream.of(Anamnesis.Question.values()).collect(java.util.stream.Collectors.toMap(q -> q, q -> q == Anamnesis.Question.BONE_OR_JOINT));
        in_fabiens(() -> profiles.add(new Anamnesis(HUGO, 1, Set.of(Vocabulary.Goal.STRENGTH), Vocabulary.Level.BEGINNER, 2, 45,
                Set.of(Vocabulary.Equipment.DUMBBELLS), Set.of(Vocabulary.Contraindication.KNEE), "My left knee hurts on the stairs.", health, null, null,
                new Anamnesis.Consent(at, Anamnesis.CONSENT_TEXT), at, null)));
    }

    /** Julien's profile once reviewed, or once he sent new answers: on both sides, as the examples ask it. */
    private void then_by_example(String example) {
        if (example.equals("Julien's profile was reviewed")) both("POST /customers/{customer}/anamnesis/review", "Marco reviews Julien's profile");
        if (example.equals("Julien's new answers wait for his coach")) {
            // not erased any more: Microcks remembers it was
            call(MICROCKS.getRestMockEndpoint(API, VERSION), "POST /customers/{customer}/anamnesis/review",
                    operations().get("POST /customers/{customer}/anamnesis/review").get("Marco reviews Julien's profile"));
            both("PUT /customers/{customer}/anamnesis", "Julien sends new answers");
        }
    }

    private void both(String operation, String example) {
        for (var base : List.of(MICROCKS.getRestMockEndpoint(API, VERSION), service.toString().replaceAll("/$", ""))) {
            call(base, operation, operations().get(operation).get(example)).then().statusCode(200);
        }
    }

    /** The other tests have their own. */
    @AfterEach
    void no_profiles() {
        for (var client : List.of(ALICE, BOB, CARLA, JULIEN, HUGO)) in_fabiens(() -> profiles.erase(client));
    }

    @Inject
    ProgramRepository programs;

    private static final UUID STRONG_BACK = UUID.fromString("72000000-0000-0000-0000-000000000001");
    private static final UUID FIRST_STEPS = UUID.fromString("72000000-0000-0000-0000-000000000021");
    private static final UUID BOBS = UUID.fromString("72000000-0000-0000-0000-000000000022");

    private Program strongBack;

    /** Alice's programme is seeded; the template and Bob's copy of it are for these tests only. */
    @BeforeEach
    void programmes() {
        if (strongBack == null) strongBack = tenants.run(TenantId.of("fabien-gerard"), () -> programs.findOne(STRONG_BACK)).await().atMost(Duration.ofSeconds(10));
        programmes_as_told();
    }

    private void programmes_as_told() {
        in_fabiens(() -> programs.save(strongBack));
        in_fabiens(() -> programs.eraseOf(BOB));
        in_fabiens(() -> programs.eraseOf(HUGO));
        var push = UUID.fromString("70000000-0000-0000-0000-000000000003");
        var plank = UUID.fromString("70000000-0000-0000-0000-000000000005");
        var session = new Program.Session("A", null, List.of(new Program.Block(push, 3, 8, null, null, null, 60, null), new Program.Block(plank, 3, null, 20, null, null, 60, null)));
        var at = Instant.parse("2026-12-01T10:00:00Z");
        in_fabiens(() -> programs.save(new Program(FIRST_STEPS, null, "First steps, 4 weeks", null, 4, null, Program.Status.DRAFT, List.of(session), "fabien", at)));
        in_fabiens(() -> programs.save(new Program(BOBS, BOB, "First steps, 4 weeks", null, 4, LocalDate.now(), Program.Status.DRAFT, List.of(session),
                "c0000000-0000-0000-0000-000000000002", at)));
    }

    @AfterEach
    void no_programmes() {
        in_fabiens(() -> programs.save(strongBack));
        in_fabiens(() -> programs.remove(FIRST_STEPS));
        in_fabiens(() -> programs.eraseOf(BOB));
        in_fabiens(() -> programs.eraseOf(HUGO));
    }

    @Inject
    ExerciseRepository exercises;
    @Inject
    AdoptionRepository adoptions;
    @Inject
    Pool pool;

    private static final String EXERCISE = "70000000-0000-0000-0000-0000000000";
    private static final UUID PLANK = UUID.fromString(EXERCISE + "05");
    private static final UUID SALSA = UUID.fromString(EXERCISE + "11");
    private static final UUID CUMBIA = UUID.fromString(EXERCISE + "12");
    private static final UUID WALL_SIT = UUID.fromString(EXERCISE + "51");
    private static final UUID COPY = UUID.fromString(EXERCISE + "61");

    private Exercise plank;
    private Exercise salsa;
    private Exercise cumbia;

    /** Lucia's salsa step has pictures and her cumbia is shared; then what the example tells of Fabien's library, on both sides. */
    private void library_as_told(String example) {
        library_as_before();
        if (salsa == null) {
            plank = tenants.run(TenantId.of("fabien-gerard"), () -> exercises.findOne(PLANK)).await().atMost(Duration.ofSeconds(10));
            salsa = tenants.run(TenantId.of("lucia-nunez"), () -> exercises.findOne(SALSA)).await().atMost(Duration.ofSeconds(10));
            cumbia = tenants.run(TenantId.of("lucia-nunez"), () -> exercises.findOne(CUMBIA)).await().atMost(Duration.ofSeconds(10));
        }
        var pictured = salsa.withPictures(List.of(new Picture("salsa-1.webp", "image/webp", 2048), new Picture("salsa-2.webp", "image/webp", 2048)));
        in_lucias(() -> exercises.save(pictured));
        if (!example.contains("cumbia")) in_lucias(() -> exercises.save(seen(CUMBIA, cumbia, Vocabulary.Visibility.SHARED, List.of())));
        var at = Instant.parse("2026-12-01T10:00:00Z");
        in_fabiens(() -> exercises.save(new Exercise(WALL_SIT, Map.of("en", "Wall sit", "fr", "La chaise"), Map.of(),
                Map.of("en", "Back flat against the wall\nThighs level with the floor\nBreathe and hold"), null, Vocabulary.Level.BEGINNER,
                Set.of(Vocabulary.Muscle.QUADRICEPS), Set.of(Vocabulary.Pattern.ISOMETRIC), Set.of(), Set.of(Vocabulary.Goal.ENDURANCE),
                Set.of(Vocabulary.Contraindication.KNEE), Vocabulary.Visibility.PRIVATE, "c0000000-0000-0000-0000-000000000002",
                List.of(new Picture("wall-sit-1.webp", "image/webp", 2048)), at)));
        var played = MICROCKS.getRestMockEndpoint(API, VERSION);
        call(played, "DELETE /exercises/{id}", example("DELETE /exercises/{id}", "Marco removes the wall sit"));
        switch (example) {
            case "The library has what Marco wrote" -> call(played, "POST /exercises", example("POST /exercises", "Marco writes the wall sit"));
            case "The library uses Lucia's salsa step", "The salsa step is used already", "The library stops using Lucia's salsa step", "DELETE /exercises/{id}" -> {
                in_fabiens(() -> adoptions.add(new Adoption(SALSA, "lucia-nunez", Adoption.Kind.USE, SALSA, at)));
                call(played, "POST /marketplace/{id}/use", example("POST /marketplace/{id}/use", "Marco uses Lucia's salsa step"));
            }
            case "The library has a copy of Lucia's salsa step", "The salsa step is copied already" -> {
                in_fabiens(() -> exercises.save(seen(COPY, pictured, Vocabulary.Visibility.PRIVATE, pictured.pictures())));
                in_fabiens(() -> adoptions.add(new Adoption(COPY, "lucia-nunez", Adoption.Kind.COPY, SALSA, at)));
                call(played, "POST /marketplace/{id}/copy", example("POST /marketplace/{id}/copy", "Marco copies Lucia's salsa step"));
            }
            case "The library has the exercise it bought" -> {
                for (var base : List.of(played, service.toString().replaceAll("/$", ""))) {
                    RestAssured.given().header("X-PTA-Tenant", "fabien-gerard").contentType("application/json")
                            .body("{\"pack\":\"73000000-0000-0000-0000-000000000011\",\"order\":\"0d000000-0000-0000-0000-000000000003\"}")
                            .post(base + "/licences").then().statusCode(200);
                }
            }
            case "Lucia shares the cumbia no more" -> call(played, "POST /marketplace/{id}/use", example("POST /marketplace/{id}/use", "The cumbia is no longer shared"));
            default -> { }
        }
    }

    private static Exercise seen(UUID id, Exercise x, Vocabulary.Visibility visibility, List<Picture> pictures) {
        return new Exercise(id, x.name(), x.description(), x.instructions(), x.videoUrl(), x.level(), x.muscles(), x.patterns(), x.equipment(), x.goals(),
                x.contraindications(), visibility, id.equals(COPY) ? "c0000000-0000-0000-0000-000000000002" : x.author(), pictures, x.updatedAt());
    }

    /** As it was seeded: neither the next example nor the other tests see what these told. */
    @AfterEach
    void library_as_before() {
        if (salsa == null) return;
        in_lucias(() -> exercises.save(salsa));
        in_lucias(() -> exercises.save(cumbia));
        in_fabiens(() -> exercises.save(plank));
        in_fabiens(() -> adoptions.removeUse(SALSA));
        var all = tenants.run(TenantId.of("fabien-gerard"), () -> exercises.find(ExerciseRepository.Search.all())).await().atMost(Duration.ofSeconds(10));
        for (var one : all) {
            if (List.of("Wall sit", "Salsa basic step").contains(one.nameIn("en"))) in_fabiens(() -> exercises.remove(one.id()).flatMap(x -> adoptions.forget(one.id())));
        }
        // a pack is bought for good
        pool.query("DELETE FROM training.licence WHERE tenant_id = 'fabien-gerard'").execute().await().atMost(Duration.ofSeconds(10));
    }

    private static Example example(String operation, String name) {
        return operations().get(operation).get(name);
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
            programmes_as_told();
            library_as_told(operation.startsWith("POST /marketplace") ? "The cumbia is no longer shared" : operation);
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
        return Stream.concat(examples(true), examples(false));
    }

    /** Told once Julien's profile was reviewed, or sent again: after the examples it waits in. */
    private static final Set<String> LAST = Set.of("Julien's profile was reviewed", "Julien's new answers wait for his coach");

    private Stream<DynamicTest> examples(boolean asFirst) {
        return operations().entrySet().stream().flatMap(operation -> operation.getValue().entrySet().stream()
                .filter(example -> !LAST.contains(example.getKey()) == asFirst)
                .map(example -> DynamicTest.dynamicTest(example.getKey(), () -> {
                    granted(MICROCKS.getRestMockEndpoint(API, VERSION));
                    granted(service.toString().replaceAll("/$", ""));
                    sold();
                    profiles_as_told();
                    programmes_as_told();
                    library_as_told(example.getKey());
                    then_by_example(example.getKey());
                    var mock = call(MICROCKS.getRestMockEndpoint(API, VERSION), operation.getKey(), example.getValue());
                    var real = call(service.toString().replaceAll("/$", ""), operation.getKey(), example.getValue());
                    assertThat(real.statusCode()).as("answered %s, played %s", real.asString(), mock.asString()).isEqualTo(mock.statusCode());
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    // told now: when, and the new programme's own id
                    if (List.of("Julien sends new answers", "Julien's new answers wait for his coach").contains(example.getKey())) ((ObjectNode) said).remove("submittedAt");
                    if (said.path("review").has("at") && said.get("customer").asString().equals(JULIEN.toString())) ((ObjectNode) said.get("review")).remove("at");
                    if (said.has("updatedAt")) ((ObjectNode) said).remove("updatedAt");
                    if (example.getKey().equals("Marco adds a picture of the wall sit")) ((ObjectNode) said).remove("name");
                    if (Set.of("POST /exercises", "POST /marketplace/{id}/copy").contains(operation.getKey())) ((ObjectNode) said).remove("id");
                    // only the names of the pictures are told here: there is no file to copy
                    if (example.getKey().equals("Marco copies Lucia's salsa step")) ((ObjectNode) said).remove("pictures");
                    if (operation.getKey().startsWith("POST /programs") && said.has("id")) ((ObjectNode) said).remove("id");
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
        if (example.body() instanceof String picture) request.body(picture.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        else if (example.body() != null) request.contentType("application/json").body(JSON.writeValueAsString(example.body()));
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
