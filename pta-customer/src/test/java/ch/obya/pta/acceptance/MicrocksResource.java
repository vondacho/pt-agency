package ch.obya.pta.acceptance;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.testcontainers.utility.DockerImageName;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * The services pta-customer calls, played by Microcks from their own contracts and examples ({@code pta-<module>/doc});
 * each checks its examples against itself (its ContractTest, which pta-customer's runs in the same Microcks).
 */
public class MicrocksResource implements QuarkusTestResourceLifecycleManager {

    private static final Path MADE_UP = Path.of("src", "test", "resources", "microcks");

    /** How long pta-customer waits for the catalogue here, in milliseconds. */
    static final int PATIENCE = 1500;

    public static final MicrocksContainer MICROCKS = new MicrocksContainer(DockerImageName.parse("microcks/microcks-uber:1.13.2")
            .asCompatibleSubstituteFor("quay.io/microcks/microcks-uber"));

    @Override
    public Map<String, String> start() {
        // to the host: Microcks calls pta-customer itself in its ContractTest
        MICROCKS.withAccessToHost(true).start();
        play("pta-shopping");
        play("pta-tenant");
        play("pta-booking");
        play("pta-training");
        load(MADE_UP.resolve("articles.yaml").toFile(), false);
        studios();
        // Microcks' first scripted answer is slow (its script engine starts): not to be taken for a service that is too late
        given().urlEncodingEnabled(false).get(address("Tenant API") + "/tenants/studio-1").then().statusCode(200).body("id", equalTo("studio-1"));
        return Map.of(
                "quarkus.rest-client.shopping.url", address("Shopping API"),
                "quarkus.rest-client.shopping.read-timeout", String.valueOf(PATIENCE),
                "quarkus.rest-client.booking.url", address("Booking API"),
                "quarkus.rest-client.training.url", address("Training API"),
                "quarkus.rest-client.tenant.url", address("Tenant API"));
    }

    @Override
    public void stop() {
        MICROCKS.stop();
    }

    private static String address(String api) {
        return MICROCKS.getRestMockEndpoint(api, "1.0.0").replace(" ", "%20");
    }

    private static void play(String module) {
        var doc = Path.of("..", module, "doc");
        load(doc.resolve("openapi.json").toFile(), true);
        load(doc.resolve("examples.yaml").toFile(), false);
        var metadata = doc.resolve("metadata.yaml").toFile();
        if (metadata.exists()) load(metadata, false);
    }

    /** From now on pta-shopping knows no article (404) or is out of order (503, which no contract says), until {@link #inOrder}. */
    public static void articlesAnswer(int status) {
        var module = "pta-shopping";
        var api = "Shopping API";
        var operation = "GET /articles/{id}";
        write(module, "failure", """
                apiVersion: mocks.microcks.io/v1alpha1
                kind: APIExamples
                metadata:
                  name: %1$s
                  version: 1.0.0
                operations:
                  '%2$s':
                    Answer %3$d:
                      request:
                        parameters: { id: 00000000-0000-0000-0000-000000000%3$d }
                      response:
                        status: '%3$d'
                        mediaType: application/json
                        body: {}
                """.formatted(api, operation, status));
        write(module, "out-of-order", """
                apiVersion: mocks.microcks.io/v1alpha1
                kind: APIMetadata
                metadata:
                  name: %1$s
                  version: 1.0.0
                operations:
                  '%2$s':
                    delay: 0
                    dispatcher: GROOVY
                    dispatcherRules: return "Answer %3$d"
                """.formatted(api, operation, status));
    }

    /** pta-shopping answers as its own metadata says again. */
    public static void inOrder() {
        load(Path.of("..", "pta-shopping", "doc", "metadata.yaml").toFile(), false);
    }

    /** From now on pta-booking says nothing of anyone's bookings (503), until {@link #planningAnswers}. */
    public static void planningOutOfOrder() {
        planningOutOfOrder(0);
    }

    /** The same, after {@code milliseconds}. */
    public static void planningOutOfOrder(int milliseconds) {
        var api = "Booking API";
        for (var operation : new String[]{"GET /participants/{id}/closure", "POST /participants/{id}/closure", "POST /participants/{id}/erasure"}) {
            var name = operation.substring(0, operation.indexOf(' ')).toLowerCase() + operation.substring(operation.lastIndexOf('/') + 1);
            write("pta-booking", "failure-" + name, """
                    apiVersion: mocks.microcks.io/v1alpha1
                    kind: APIExamples
                    metadata:
                      name: %1$s
                      version: 1.0.0
                    operations:
                      '%2$s':
                        Out of order:
                          request:
                            parameters: { id: 00000000-0000-0000-0000-000000000503 }%3$s
                          response:
                            status: '503'
                            mediaType: application/json
                            body: {}
                    """.formatted(api, operation, !name.equals("postclosure") ? "" : "\n        body: { before: '2100-01-01T00:00:00Z' }"));
            write("pta-booking", "out-of-order-" + name, """
                    apiVersion: mocks.microcks.io/v1alpha1
                    kind: APIMetadata
                    metadata:
                      name: %1$s
                      version: 1.0.0
                    operations:
                      '%2$s':
                        delay: %3$d
                        dispatcher: GROOVY
                        dispatcherRules: return "Out of order"
                    """.formatted(api, operation, milliseconds));
        }
    }

    /** pta-booking answers as its own metadata says again. */
    public static void planningAnswers() {
        load(Path.of("..", "pta-booking", "doc", "metadata.yaml").toFile(), false);
    }

    private static void write(String module, String name, String content) {
        try {
            var file = Files.createDirectories(Path.of("target", "microcks")).resolve(module + "-" + name + ".yaml");
            Files.writeString(file, content);
            load(file.toFile(), false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The made-up studios of the tests, beside the businesses pta-tenant's examples tell. */
    private static void studios() {
        load(MADE_UP.resolve("studios.yaml").toFile(), false);
        try {
            var metadata = Files.readString(Path.of("..", "pta-tenant", "doc", "metadata.yaml"));
            var unknown = "        default: return \"There is no such business\"\n";
            assertThat(metadata).containsOnlyOnce(unknown);
            write("pta-tenant", "studios", metadata.replace(unknown, """
                            case ~/(studio|other|quoted|demo)-[0-9]+/:
                              requestContext.studio = (mockRequest.getRequest().getRequestURI() =~ "tenants/([^/?]+)")[0][1]
                              def kind = requestContext.studio.split("-")[0]
                              return "A test " + (kind == "other" ? "studio" : kind)
                    """ + unknown));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void load(File artifact, boolean main) {
        try {
            if (main) MICROCKS.importAsMainArtifact(artifact);
            else MICROCKS.importAsSecondaryArtifact(artifact);
        } catch (Exception e) {
            throw new IllegalStateException("Microcks refused " + artifact, e);
        }
    }
}
