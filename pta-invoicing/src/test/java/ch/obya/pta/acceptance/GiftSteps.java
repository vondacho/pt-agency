package ch.obya.pta.acceptance;

import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** A pass Alice offers to Nora: kept and sent by pta-customer, paid here. */
@ScenarioScope
public class GiftSteps {

    @Inject
    World world;

    private final String gift = UUID.randomUUID().toString();
    private Response answer;

    @Given("Alice offers a pass to Nora")
    public void offers() {
        world.clientIs(World.ALICE); // whose any gift is, in pta-customer's examples
        assertThat(state()).isEqualTo("UNPAID");
    }

    @Given("Alice went to pay for a pass offered to Nora")
    public void went_to_pay() {
        offers();
        world.opened(world.tryToPayGift(gift, World.ALICE));
    }

    @Given("Alice paid for a pass offered to Nora")
    public void paid() {
        went_to_pay();
        world.paid(world.placed(0));
        assertThat(state()).isEqualTo("SENT");
    }

    @Given("Nora used the pass Alice paid for")
    public void used() {
        paid();
        world.calling().body(Map.of("token", gift, "customer", UUID.randomUUID().toString())).post(World.customers("/gifts/acceptance")).then().statusCode(200);
        assertThat(state()).isEqualTo("USED");
    }

    @Given("the gift was cancelled")
    public void cancelled() {
        world.calling().delete(World.customers("/gifts/" + gift)).then().statusCode(204);
    }

    @When("Bob wants to pay for it")
    public void someone_else_wants_to_pay() {
        answer = world.tryToPayGift(gift, UUID.randomUUID().toString());
    }

    @When("the owner takes it back")
    @When("the owner wants to take it back")
    public void takes_back() {
        answer = world.shop().post("/orders/{id}/gift-refund", world.placed(0));
    }

    @Then("Nora's link has not left")
    public void has_not_left() {
        assertThat(state()).isEqualTo("UNPAID");
    }

    @Then("Nora's link leaves, once")
    public void leaves_once() {
        assertThat(state()).isEqualTo("SENT");
        var given = world.order(world.placed(0));
        assertThat(given.getString("status")).isEqualTo("ACTIVATED");
        world.paid(world.placed(0));
        world.aMinuteLater();
        assertThat(world.order(world.placed(0)).getString("activatedAt")).isEqualTo(given.getString("activatedAt"));
    }

    @Then("he is told there is no such gift")
    public void no_such_gift() {
        answer.then().statusCode(404).body("code", equalTo("UnknownGift"));
    }

    @Then("the gift is cancelled")
    public void is_cancelled() {
        answer.then().statusCode(200);
        assertThat(state()).isEqualTo("CANCELLED");
    }

    @Then("it is refused, as it was used")
    public void refused() {
        answer.then().statusCode(409).body("code", equalTo("GiftNotRefundable"));
        assertThat(state()).isEqualTo("USED");
    }

    @Then("Alice's payment is not refunded")
    public void not_refunded() {
        assertThat(world.status(world.placed(0))).isEqualTo("ACTIVATED");
        assertThat(world.refunds(world.placed(0))).isZero();
    }

    /** The gift as pta-customer has it. */
    private String state() {
        return world.calling().get(World.customers("/gifts/" + gift)).then().statusCode(200).extract().path("state");
    }
}
