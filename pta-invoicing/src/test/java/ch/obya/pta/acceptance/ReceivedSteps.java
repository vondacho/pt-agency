package ch.obya.pta.acceptance;

import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.invoicing.Tenancy;

import static org.assertj.core.api.Assertions.assertThat;

/** What a business reads of the payments it received. */
@ScenarioScope
public class ReceivedSteps {

    @Inject
    World world;

    private List<Map<String, Object>> received;

    @Given("he paid for a pass after it")
    public void paid_for_a_pass_after_it() {
        world.goToPay(World.CARD);
        world.paid(world.placed(1));
    }

    @Given("the training was cancelled in time")
    public void the_training_was_cancelled() {
        world.cancelled(world.placed(0));
        assertThat(world.status(world.placed(0))).isEqualTo("REFUNDED");
    }

    @When("the business looks at its payments")
    public void the_business_looks() {
        received = payments(world.shop());
    }

    @When("another business looks at its payments")
    public void another_business_looks() {
        received = payments(Tenancy.as(Tenancy.LUCIA));
    }

    private static List<Map<String, Object>> payments(RequestSpecification business) {
        return business.get("/payments").then().statusCode(200).extract().jsonPath().getList("$");
    }

    @Then("it finds the pass first, then the training, refunded")
    public void finds_both() {
        var both = received.stream().filter(p -> world.placed().contains(p.get("id"))).toList();
        assertThat(both).extracting(p -> p.get("id")).containsExactly(world.placed(1), world.placed(0));
        assertThat(both).extracting(p -> p.get("status")).containsExactly("ACTIVATED", "REFUNDED");
        assertThat(both).allSatisfy(p -> assertThat(p.get("paidAt")).isNotNull());
        assertThat(both.get(1).get("refundedAt")).isNotNull();
    }

    @Then("her order is not among them")
    @Then("it does not find Bob's")
    public void not_among_them() {
        assertThat(received).extracting(p -> p.get("id")).doesNotContain(world.placed(0));
    }
}
