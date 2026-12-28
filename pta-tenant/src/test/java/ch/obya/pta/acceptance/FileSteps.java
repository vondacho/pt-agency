package ch.obya.pta.acceptance;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static org.assertj.core.api.Assertions.assertThat;

/** The files of Lucia's brand. */
@ScenarioScope
public class FileSteps {

    private static final String LOGO = "logo.png";

    @Inject
    World world;

    static byte[] picture(int width, int height) {
        try {
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", bytes);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Given("Lucia adds her logo")
    public void adds_her_logo() {
        World.addFile(world.luciasBusiness(), LOGO, picture(40, 20)).then().statusCode(200);
    }

    @Then("her site shows it, and its size is known")
    public void her_site_shows_it() {
        shows(40, 20);
    }

    private void shows(int width, int height) {
        var shown = World.file(world.business(), LOGO).then().statusCode(200).contentType("image/png").extract().asByteArray();
        assertThat(shown).isEqualTo(picture(width, height));
        var files = io.restassured.RestAssured.given().get("/tenants/{id}/assets", world.business()).then().statusCode(200).extract().jsonPath();
        assertThat(files.getList("name")).asList().containsExactly(LOGO);
        assertThat(files.getInt("[0].width")).isEqualTo(width);
        assertThat(files.getInt("[0].height")).isEqualTo(height);
    }

    @When("she replaces it, then removes it")
    public void replaces_then_removes_it() {
        World.addFile(world.business(), LOGO, picture(10, 30)).then().statusCode(200);
        shows(10, 30);
        io.restassured.RestAssured.given().delete("/tenants/{id}/assets/{name}", world.business(), LOGO).then().statusCode(204);
    }

    @Then("her site has no logo")
    public void her_site_has_no_logo() {
        World.file(world.business(), LOGO).then().statusCode(404);
    }

    @When("Lucia adds a file named {string}")
    public void adds_a_file(String name) {
        adds(name, "alert(1)");
    }

    @When("Lucia adds a text named {string}")
    public void adds_a_text(String name) {
        adds(name, "not a picture");
    }

    @When("Lucia adds a {string} that cannot be read")
    public void adds_what_cannot_be_read(String name) {
        adds(name, "{ \"fr\": ");
    }

    private void adds(String name, String content) {
        world.answered(World.addFile(world.luciasBusiness(), name, content.getBytes()));
    }

    @Then("the file is refused, and she is told why")
    public void the_file_is_refused() {
        assertThat(world.answer().statusCode()).isEqualTo(400);
        assertThat(world.answer().<String>path("detail")).isNotBlank();
        assertThat(io.restassured.RestAssured.given().get("/tenants/{id}/assets", world.business()).jsonPath().getList("name")).asList().isEmpty();
    }
}
