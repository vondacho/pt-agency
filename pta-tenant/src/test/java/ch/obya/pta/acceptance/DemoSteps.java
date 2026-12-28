package ch.obya.pta.acceptance;

import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static org.assertj.core.api.Assertions.assertThat;

/** Demo businesses, removed when they are no longer needed; real ones, which are not. */
@ScenarioScope
public class DemoSteps {

    private static final String LOGO = "logo.png";

    @Inject
    World world;

    @Given("the demo gym has an address and a logo")
    public void the_demo_gym() {
        world.registers("demo-gym", Map.of("demo", true, "hosts", List.of(World.host(world.address("gym"), "WWW"))));
        World.addFile(world.business(), LOGO, FileSteps.picture(4, 4)).then().statusCode(200);
    }

    @When("Olga removes it")
    public void removes_it() {
        world.answered(World.remove(world.business()));
    }

    @Then("the gym, its address and its logo are gone")
    public void all_is_gone() {
        assertThat(world.answer().statusCode()).isEqualTo(204);
        assertThat(isThere()).isFalse();
        World.at(world.address("gym"), "WWW").then().statusCode(404);
        World.file(world.business(), LOGO).then().statusCode(404);
    }

    private boolean isThere() {
        return io.restassured.RestAssured.given().get("/tenants/{id}", world.business()).statusCode() == 200;
    }

    @When("Olga removes Lucia's business")
    public void removes_lucias_business() {
        world.answered(World.remove(world.luciasBusiness()));
    }

    @Then("it is refused, and Lucia's business is still there")
    public void it_is_still_there() {
        refused();
        assertThat(isThere()).isTrue();
    }

    private void refused() {
        assertThat(world.answer().statusCode()).isEqualTo(409);
        assertThat(world.answer().<String>path("detail")).isNotBlank();
    }

    @When("Lucia's business is changed into a demo one")
    public void changed_into_a_demo_one() {
        world.luciasBusiness();
        changes(true);
    }

    @When("it is changed into a real business")
    public void changed_into_a_real_one() {
        changes(false);
    }

    private void changes(boolean demo) {
        Map<String, Object> read = World.read(world.business()).getMap("");
        read.put("demo", demo);
        world.answered(World.put(world.business(), read));
    }

    @Then("^it is refused, and it is still a (real|demo) one$")
    public void still_the_same(String kind) {
        refused();
        assertThat(World.read(world.business()).getBoolean("demo")).isEqualTo(kind.equals("demo"));
    }

    @Given("a file is added to a demo business at the moment it is removed")
    public void added_while_removed() {
        for (int i = 0; i < World.TRIES; i++) {
            var gym = world.registers("gym" + i, Map.of("demo", true));
            World.atTheSameTime(() -> World.addFile(gym, LOGO, FileSteps.picture(4, 4)), () -> World.remove(gym))
                    .forEach(answer -> assertThat(answer.statusCode()).isIn(200, 204, 404));
        }
    }

    @When("another business is registered under the same short name")
    public void another_is_registered() {
        for (int i = 0; i < World.TRIES; i++) world.registers("gym" + i, Map.of("demo", true));
    }

    @Then("it does not have that file")
    public void it_does_not_have_it() {
        for (int i = 0; i < World.TRIES; i++) World.file(world.named("gym" + i), LOGO).then().statusCode(404);
    }
}
