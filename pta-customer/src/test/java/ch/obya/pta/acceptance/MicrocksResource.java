package ch.obya.pta.acceptance;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;

import org.testcontainers.utility.DockerImageName;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

/**
 * The services pta-customer calls, played by Microcks from their own contracts and examples ({@code pta-<module>/doc});
 * each checks its examples against itself (its ContractTest, which pta-customer's runs in the same Microcks).
 */
public class MicrocksResource implements QuarkusTestResourceLifecycleManager {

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
        return Map.of(
                "quarkus.rest-client.shopping.url", address("Shopping API"),
                "quarkus.rest-client.shopping.read-timeout", String.valueOf(PATIENCE),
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

    static void load(File artifact, boolean main) {
        try {
            if (main) MICROCKS.importAsMainArtifact(artifact);
            else MICROCKS.importAsSecondaryArtifact(artifact);
        } catch (Exception e) {
            throw new IllegalStateException("Microcks refused " + artifact, e);
        }
    }
}
