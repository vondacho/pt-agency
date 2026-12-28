package ch.obya.pta.acceptance;

import jakarta.inject.Inject;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

/** Products paid online and collected at the studio, Lucia's. */
@ScenarioScope
public class ProductSteps {

    @Inject
    World world;

    private String firstTime;
    private String secondTime;
    private boolean soldOut;

    @Given("Alice went to pay for a bottle")
    public void went_to_pay_for_a_bottle() {
        world.atLucias();
        world.goToPay(World.BOTTLE);
    }

    @Given("Alice's bottle waits at the studio")
    public void a_bottle_waits() {
        went_to_pay_for_a_bottle();
        world.paid(world.placed(0));
        waits();
    }

    @Given("bottles are sold out meanwhile")
    public void bottles_are_sold_out() {
        soldOut = true;
        MicrocksResource.bottles(true);
        world.tryToPay(World.BOTTLE).then().statusCode(409).body("code", equalTo("SoldOut"));
    }

    @After
    public void bottles_are_back() {
        if (soldOut) MicrocksResource.bottles(false);
    }

    @When("it is handed over to her twice")
    public void handed_over_twice() {
        firstTime = handOver();
        secondTime = handOver();
    }

    private String handOver() {
        return world.shop().post("/orders/{id}/hand-over", world.placed(0)).then().statusCode(200).extract().path("handedOverAt");
    }

    @Then("the first time is kept")
    public void the_first_time_is_kept() {
        assertThat(firstTime).isNotBlank().isEqualTo(secondTime);
    }

    @Then("the studio has nothing to hand over")
    @Then("it waits no more")
    public void does_not_wait() {
        world.shop().get("/orders/to-collect").then().statusCode(200).body("id", not(hasItem(world.placed(0))));
    }

    @Then("the bottle waits for her at the studio")
    public void waits() {
        world.shop().get("/orders/to-collect").then().statusCode(200).body("id", hasItem(world.placed(0)));
        assertThat(world.refunds(world.placed(0))).isZero();
    }
}
