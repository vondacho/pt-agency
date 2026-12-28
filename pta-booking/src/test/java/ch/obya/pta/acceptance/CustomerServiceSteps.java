package ch.obya.pta.acceptance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;

import static org.assertj.core.api.Assertions.assertThat;

/** pta-customer when it does not do well: the delay of its Microcks metadata, for one scenario. */
public class CustomerServiceSteps {

    private static final Path METADATA = Path.of("..", "pta-customer", "doc", "metadata.yaml");

    /** Only the scenarios of AcceptanceTest have Microcks: BookingATest's share these steps without it. */
    private static boolean slow;

    @Given("the clients' service does not answer in time")
    public void it_does_not_answer_in_time() throws IOException {
        var metadata = Files.readString(METADATA);
        assertThat(metadata).contains("delay: 0");
        var slowed = Files.createDirectories(Path.of("target", "microcks")).resolve("metadata.yaml");
        Files.writeString(slowed, metadata.replace("delay: 0", "delay: " + 2 * MicrocksResource.PATIENCE));
        slow = true;
        MicrocksResource.load(slowed.toFile(), false);
    }

    @After
    public void it_answers_again() {
        if (!slow) return;
        MicrocksResource.load(METADATA.toFile(), false);
        slow = false;
    }
}
