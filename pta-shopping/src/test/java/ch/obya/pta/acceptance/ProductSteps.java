package ch.obya.pta.acceptance;

import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static org.assertj.core.api.Assertions.assertThat;

/** Products: on sale or sold out, as the owner says. */
@ScenarioScope
public class ProductSteps {

    @Inject
    World world;

    @Given("the T-shirt is on sale")
    public void on_sale() {
        world.sells("T-shirt", "PRODUCT", Map.of());
        assertThat(soldOut()).isFalse();
    }

    @Given("the T-shirt is sold out")
    public void sold_out() {
        world.sells("T-shirt", "PRODUCT", Map.of("soldOut", true));
        still_sold_out();
    }

    @When("Lucia marks it as sold out")
    public void marks_as_sold_out() {
        world.change(world.article("T-shirt", "PRODUCT", Map.of("soldOut", true)));
    }

    @When("Lucia changes its price")
    public void changes_its_price() {
        world.change(world.article("T-shirt", "PRODUCT", Map.of("price", Map.of("value", 30.0))));
        assertThat(world.read(world.article()).getDouble("price.value")).isEqualTo(30.0);
    }

    @When("Lucia marks a pass as sold out")
    public void marks_a_pass() {
        world.sells("Pass", "PASS", Map.of());
        world.change(world.article("Pass", "PASS", Map.of("soldOut", true)));
    }

    @Then("the shop still shows it, as sold out")
    public void shown_as_sold_out() {
        assertThat(World.onSale(world.article())).isTrue();
        assertThat(soldOut()).isTrue();
    }

    @Then("it is still sold out")
    public void still_sold_out() {
        assertThat(soldOut()).isTrue();
    }

    @Then("the pass is still sold")
    public void still_sold() {
        assertThat(World.onSale(world.article())).isTrue();
        assertThat(soldOut()).isFalse();
    }

    private boolean soldOut() {
        return world.read(world.article()).getBoolean("soldOut");
    }
}
