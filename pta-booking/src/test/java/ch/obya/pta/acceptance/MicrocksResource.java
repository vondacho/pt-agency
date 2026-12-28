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

/**
 * The services pta-booking calls, played by Microcks from their own contracts, examples and metadata
 * ({@code pta-<module>/doc}); each checks its examples against itself (its ContractTest).
 */
public class MicrocksResource implements QuarkusTestResourceLifecycleManager {

    /** How long pta-booking waits for an answer here (milliseconds), so that a time-out does not take long. */
    static final int PATIENCE = 1500;

    static final MicrocksContainer MICROCKS = new MicrocksContainer(DockerImageName.parse("microcks/microcks-uber:1.13.2")
            .asCompatibleSubstituteFor("quay.io/microcks/microcks-uber"));

    @Override
    public Map<String, String> start() {
        MICROCKS.start();
        play("pta-customer");
        play("pta-shopping");
        // Microcks' first scripted answer is slow (its script engine starts): not to be taken for a service that is too late
        given().urlEncodingEnabled(false).header("X-PTA-Tenant", "fabien-gerard").get(address("Customer API") + "/customers/20000000-0000-0000-0000-00000000000a/subscriptions")
                .then().statusCode(200);
        given().urlEncodingEnabled(false).header("X-PTA-Tenant", "lucia-nunez").get(address("Shopping API") + "/articles/11000000-0000-0000-0000-000000000001/subscriptions")
                .then().statusCode(200);
        return Map.of(
                "quarkus.rest-client.customer.url", address("Customer API"),
                "quarkus.rest-client.customer.read-timeout", String.valueOf(PATIENCE),
                "quarkus.rest-client.shopping.url", address("Shopping API"));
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

    /** From now on this operation answers 503, until {@link #inOrder}. No contract says so: any service may be out of order. */
    public static void outOfOrder(String module, String api, String operation) {
        write(module, "failure", """
                apiVersion: mocks.microcks.io/v1alpha1
                kind: APIExamples
                metadata:
                  name: %s
                  version: 1.0.0
                operations:
                  '%s':
                    Out of order:
                      request:
                        parameters: { id: 00000000-0000-0000-0000-000000000503 }
                      response:
                        status: '503'
                        mediaType: application/json
                        body: {}
                """.formatted(api, operation));
        write(module, "out-of-order", """
                apiVersion: mocks.microcks.io/v1alpha1
                kind: APIMetadata
                metadata:
                  name: %s
                  version: 1.0.0
                operations:
                  '%s':
                    delay: 0
                    dispatcher: GROOVY
                    dispatcherRules: return "Out of order"
                """.formatted(api, operation));
    }

    /** The module answers as its own metadata says again. */
    public static void inOrder(String module) {
        load(Path.of("..", module, "doc", "metadata.yaml").toFile(), false);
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

    static void load(File artifact, boolean main) {
        try {
            if (main) MICROCKS.importAsMainArtifact(artifact);
            else MICROCKS.importAsSecondaryArtifact(artifact);
        } catch (Exception e) {
            throw new IllegalStateException("Microcks refused " + artifact, e);
        }
    }
}
