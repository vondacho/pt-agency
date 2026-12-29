package ch.obya.pta.tenant;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.inject.Inject;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ch.obya.pta.tenant.application.TenantStore;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-tenant answers what its contract (doc/openapi.yaml) and its examples (doc/examples.yaml) say, so that Microcks,
 * playing it in the other modules' tests, tells them the truth.
 */
@QuarkusTest
class ContractTest {

    static final String API = "Tenant API";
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
    TenantStore store;

    /**
     * Everything as before the examples: a demo business, which the platform's operator registers. Then, on both sides,
     * what came before this one.
     */
    private void before(String operation, String example) {
        example(service.toString().replaceAll("/$", ""), "PUT /tenants/{id}", "Demo Studio is open");
        for (var id : List.of("studio-nord", "studio-sud")) store.remove(id).await().atMost(Duration.ofSeconds(10));
        for (var file : List.of("Fabien's logo goes", "Fabien's colours go")) both("DELETE /tenants/{id}/assets/{name}", file);
        if (example.equals("Olga saves Studio Sud again")) both("PUT /tenants/{id}", "Olga registers Studio Sud");
        if (example.startsWith("Studio ") && example.endsWith(" was registered")) both("PUT /tenants/{id}", "Olga registers " + example.replace(" was registered", ""));
        var files = operation.equals("GET /tenants/{id}/assets") || operation.startsWith("DELETE");
        if (files && example.contains("logo")) both("PUT /tenants/{id}/assets/{name}", "Fabien gets a logo");
        if (files && example.contains("colours")) both("PUT /tenants/{id}/assets/{name}", "Fabien gets colours");
    }

    private void both(String operation, String example) {
        example(MICROCKS.getRestMockEndpoint(API, VERSION), operation, example);
        example(service.toString().replaceAll("/$", ""), operation, example);
    }

    private static void example(String base, String operation, String example) {
        call(base, operation, operations().get(operation).get(example));
    }

    /** Microcks sends each example's request to the service and checks its answer against the contract. */
    @TestFactory
    Stream<DynamicTest> answers_follow_the_contract() {
        return operations().keySet().stream().map(operation -> DynamicTest.dynamicTest(operation, () -> {
            before(operation, "all");
            // read or removed: they are there
            if (operation.equals("GET /tenants/{id}")) for (var name : List.of("Olga registers Studio Nord", "Olga registers Studio Sud")) both("PUT /tenants/{id}", name);
            if (operation.startsWith("DELETE")) for (var name : List.of("Fabien gets a logo", "Fabien gets colours")) both("PUT /tenants/{id}/assets/{name}", name);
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
                    before(operation.getKey(), example.getKey());
                    var mock = call(MICROCKS.getRestMockEndpoint(API, VERSION), operation.getKey(), example.getValue());
                    var real = call(service.toString().replaceAll("/$", ""), operation.getKey(), example.getValue());
                    assertThat(real.statusCode()).as(real.asString()).isEqualTo(mock.statusCode());
                    if (mock.asString().isEmpty()) return;
                    var said = JSON.readTree(mock.asString());
                    var answered = JSON.readTree(real.asString());
                    assertThat(holds(answered, said)).as("answered %s, the example says %s", answered, said).isTrue();
                })));
    }

    private static Response call(String base, String operation, Example example) {
        var method = operation.substring(0, operation.indexOf(' '));
        var path = operation.substring(operation.indexOf(' ') + 1);
        var query = new java.util.HashMap<String, String>();
        for (var p : example.parameters().entrySet()) {
            if (path.contains("{" + p.getKey() + "}")) path = path.replace("{" + p.getKey() + "}", p.getValue());
            else query.put(p.getKey(), p.getValue());
        }
        var request = RestAssured.given().headers(example.headers()).queryParams(query);
        // a file's bytes as they are, anything else as JSON
        if (example.body() instanceof String text) request.body(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        else if (example.body() != null) request.body(JSON.writeValueAsString(example.body()));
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
                            ((Map<String, Object>) example.get("request")).get("body")));
                });
                all.put(operation, read);
            });
            return all;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
