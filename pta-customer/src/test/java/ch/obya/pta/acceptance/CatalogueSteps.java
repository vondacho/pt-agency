package ch.obya.pta.acceptance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;

import static org.assertj.core.api.Assertions.assertThat;

/** pta-shopping when it does not do well: the delay of its Microcks metadata, for one scenario. */
public class CatalogueSteps {

    private static final Path METADATA = Path.of("..", "pta-shopping", "doc", "metadata.yaml");

    @Given("the catalogue does not answer in time")
    public void does_not_answer_in_time() throws IOException {
        var metadata = Files.readString(METADATA);
        assertThat(metadata).contains("delay: 0");
        var slow = Files.createDirectories(Path.of("target", "microcks")).resolve("metadata.yaml");
        Files.writeString(slow, metadata.replace("delay: 0", "delay: " + 2 * MicrocksResource.PATIENCE));
        MicrocksResource.load(slow.toFile(), false);
    }

    @After("@invitations")
    public void answers_again() {
        MicrocksResource.load(METADATA.toFile(), false);
    }
}
