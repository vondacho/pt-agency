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

    @Given("the clients' service does not answer in time")
    public void it_does_not_answer_in_time() throws IOException {
        var metadata = Files.readString(METADATA);
        assertThat(metadata).contains("delay: 0");
        var slow = Files.createDirectories(Path.of("target", "microcks")).resolve("metadata.yaml");
        Files.writeString(slow, metadata.replace("delay: 0", "delay: " + 2 * MicrocksResource.PATIENCE));
        MicrocksResource.load(slow.toFile(), false);
    }

    @After
    public void it_answers_again() {
        MicrocksResource.load(METADATA.toFile(), false);
    }
}
