package ch.obya.pta.acceptance;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static ch.obya.pta.acceptance.World.LUISA;
import static ch.obya.pta.shopping.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;

/** Digital products: the files and videos they hold. */
@ScenarioScope
public class DigitalSteps {

    @Inject
    World world;

    private static final byte[] PDF = "%PDF-1.7 the training plan".getBytes(StandardCharsets.UTF_8);

    /** At most twenty per product: two each time. */
    private static final int TIMES = 10;

    private String pdf;
    private final List<String> together = new ArrayList<>();

    @Given("a digital product")
    public void a_digital_product() {
        world.sells("Mobility at home", "DIGITAL", Map.of());
    }

    @Given("a digital product holding a PDF and a video")
    @When("Luisa adds a PDF, then a link to a video")
    public void holding_a_pdf_and_a_video() {
        if (world.article() == null) a_digital_product();
        pdf = world.addFile("Plan.pdf", PDF).then().statusCode(201).extract().path("id");
        World.addLink(world.article(), "Warm-up", "https://vimeo.com/76979871").then().statusCode(201);
    }

    @When("Luisa adds a web page named {string}")
    public void adds_a_web_page(String name) {
        a_digital_product();
        world.answered(world.addFile(name, "<html>not a plan</html>".getBytes(StandardCharsets.UTF_8)));
    }

    @When("Luisa adds a video of more than 25 MB")
    public void adds_a_large_video() {
        a_digital_product();
        var video = new byte[25 * 1024 * 1024 + 1];
        System.arraycopy("    ftypisom".getBytes(StandardCharsets.US_ASCII), 0, video, 0, 12);
        world.answered(world.addFile("class.mp4", video));
    }

    @When("Luisa takes the PDF off")
    public void takes_the_pdf_off() {
        opened(200);
        as(LUISA).delete("/articles/{id}/contents/{c}", world.article(), pdf).then().statusCode(204);
    }

    @When("Luisa and her assistant each add a video at the same time")
    public void add_at_the_same_time() {
        for (int i = 0; i < TIMES; i++) {
            var hers = "Hers " + i;
            var theirs = "Theirs " + i;
            var product = world.article();
            World.atTheSameTime(() -> World.addLink(product, hers, "https://vimeo.com/1"), () -> World.addLink(product, theirs, "https://vimeo.com/2"))
                    .forEach(r -> r.then().statusCode(201));
            together.addAll(List.of(hers, theirs));
        }
    }

    @Then("it holds the PDF, then the video")
    public void holds_both_in_order() {
        assertThat(holds()).containsExactly("Plan", "Warm-up");
        opened(200);
    }

    @Then("it holds the video only")
    public void holds_the_video() {
        assertThat(holds()).containsExactly("Warm-up");
    }

    @Then("the PDF can no longer be opened")
    public void cannot_be_opened() {
        opened(404);
    }

    @Then("it holds both videos")
    public void holds_both_videos() {
        assertThat(holds()).containsExactlyInAnyOrderElementsOf(together);
    }

    private List<String> holds() {
        return world.read(world.article()).getList("contents.title");
    }

    private void opened(int status) {
        as(LUISA).get("/articles/{id}/contents/{c}", world.article(), pdf).then().statusCode(status);
    }
}
