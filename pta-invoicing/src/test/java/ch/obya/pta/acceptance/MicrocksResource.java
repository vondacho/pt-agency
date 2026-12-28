package ch.obya.pta.acceptance;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import org.testcontainers.utility.DockerImageName;

import io.github.microcks.testcontainers.MicrocksContainer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The services pta-invoicing calls, played by Microcks from their own contracts and examples ({@code pta-<module>/doc};
 * each checks its examples against itself, its ContractTest), and Stripe from the part of its contract used here
 * ({@code src/test/resources/stripe}).
 */
public class MicrocksResource implements QuarkusTestResourceLifecycleManager {

    /** How long pta-invoicing waits for an answer here, in milliseconds. */
    static final int PATIENCE = 1500;

    static final Path STRIPE = Path.of("src", "test", "resources", "stripe");
    static final Path SHOPPING = Path.of("..", "pta-shopping", "doc");
    static final Path CUSTOMER = Path.of("..", "pta-customer", "doc");

    static final MicrocksContainer MICROCKS = new MicrocksContainer(DockerImageName.parse("microcks/microcks-uber:1.13.2")
            .asCompatibleSubstituteFor("quay.io/microcks/microcks-uber"));

    @Override
    public Map<String, String> start() {
        // it calls pta-invoicing too, to check its contract (ContractTest)
        MICROCKS.withAccessToHost(true).start();
        var settings = new HashMap<String, String>();
        plays("shopping", SHOPPING, "openapi.json", "Shopping API", settings);
        plays("tenant", Path.of("..", "pta-tenant", "doc"), "openapi.json", "Tenant API", settings);
        plays("customer", CUSTOMER, "openapi.json", "Customer API", settings);
        plays("booking", Path.of("..", "pta-booking", "doc"), "openapi.json", "Booking API", settings);
        plays("training", Path.of("..", "pta-training", "doc"), "openapi.json", "Training API", settings);
        plays("stripe", STRIPE, "openapi.yaml", "Stripe API", settings);
        warmUp();
        settings.put("quarkus.rest-client.customer.read-timeout", String.valueOf(PATIENCE));
        settings.put("quarkus.rest-client.stripe.read-timeout", String.valueOf(PATIENCE));
        settings.put("pta.payment.application-fee-percent", "5");
        return settings;
    }

    @Override
    public void stop() {
        MICROCKS.stop();
    }

    /** Microcks takes long over its first answers, longer than pta-invoicing waits: they are given here, to nobody. */
    private static void warmUp() {
        var nobody = "0f000000-0000-0000-0000-000000000000";
        var form = given().urlEncodingEnabled(false).contentType("application/x-www-form-urlencoded");
        form.body("client_reference_id=" + nobody).post(address("Stripe API") + "/v1/checkout/sessions").then().statusCode(200);
        given().urlEncodingEnabled(false).get(address("Stripe API") + "/v1/checkout/sessions/cs_" + nobody).then().statusCode(200);
        form.body("payment_intent=pi_cs_" + nobody).header("Idempotency-Key", nobody).post(address("Stripe API") + "/v1/refunds").then().statusCode(200);
        var json = given().urlEncodingEnabled(false).contentType("application/json").header("X-PTA-Tenant", "fabien-gerard");
        json.get(address("Customer API") + "/customers/" + nobody + "/purchases/eligibility?article=" + nobody).then().statusCode(200);
        json.body("{\"articleId\":\"" + nobody + "\"}").put(address("Customer API") + "/customers/" + nobody + "/purchases/" + nobody).then().statusCode(200);
    }

    static String address(String api) {
        return MICROCKS.getRestMockEndpoint(api, "1.0.0").replace(" ", "%20");
    }

    private static void plays(String client, Path doc, String contract, String api, Map<String, String> settings) {
        load(doc.resolve(contract).toFile(), true);
        load(doc.resolve("examples.yaml").toFile(), false);
        if (Files.exists(doc.resolve("metadata.yaml"))) answersAgain(doc);
        settings.put("quarkus.rest-client." + client + ".url", address(api));
    }

    /** From now on the operation answers too late, whatever it does meanwhile. */
    static void answersTooLate(Path doc, String operation) {
        try {
            var metadata = Files.readString(doc.resolve("metadata.yaml"));
            var now = "  '" + operation + "':\n    delay: 0\n";
            assertThat(metadata).contains(now);
            var slow = Files.createDirectories(Path.of("target", "microcks")).resolve("metadata.yaml");
            Files.writeString(slow, metadata.replace(now, now.replace("0\n", 2 * PATIENCE + "\n")));
            load(slow.toFile(), false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** From now on the bottle is sold out, or not. */
    static void bottles(boolean soldOut) {
        try {
            var examples = Files.readString(SHOPPING.resolve("examples.yaml"));
            assertThat(examples).containsOnlyOnce("soldOut: false");
            var now = Files.createDirectories(Path.of("target", "microcks")).resolve("examples.yaml");
            Files.writeString(now, examples.replace("soldOut: false", "soldOut: " + soldOut));
            load(now.toFile(), false);
            answersAgain(SHOPPING);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void answersAgain(Path doc) {
        load(doc.resolve("metadata.yaml").toFile(), false);
    }

    private static void load(File artifact, boolean main) {
        try {
            if (main) MICROCKS.importAsMainArtifact(artifact);
            else MICROCKS.importAsSecondaryArtifact(artifact);
        } catch (Exception e) {
            throw new IllegalStateException("Microcks refused " + artifact, e);
        }
    }
}
