package ch.obya.pta.acceptance;

import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

/** Lucia paid on her own Stripe account, by clients and by another business. */
@ScenarioScope
public class BusinessSteps {

    @Inject
    World world;

    private String latestCheckout;
    private Response answer;
    private String pack = World.LUCIAS_PACK;

    @Given("Lucia's account takes payments, and the platform's fee is 5%")
    public void takes_payments() {
        world.atLucias(); // the fee: MicrocksResource
    }

    @Given("Lucia has not finished setting up her account")
    public void not_finished() {
        world.setsItsAccountUp();
        world.accountIs(false);
    }

    @When("Stripe tells that her account is ready")
    public void is_ready() {
        world.accountIs(true);
    }

    @Then("her shop does not offer to pay online")
    public void does_not_offer() {
        world.shop().get("/checkouts/availability").then().statusCode(200).body("available", equalTo(false));
        world.tryToPay(World.LUCIAS_CARD).then().statusCode(503).body("code", equalTo("PaymentsNotConnected"));
    }

    @Then("her shop offers to pay online")
    public void offers() {
        world.shop().get("/checkouts/availability").then().statusCode(200).body("available", equalTo(true));
        world.goToPay(World.LUCIAS_CARD);
    }

    @When("a client pays her {int} francs")
    public void a_client_pays(int francs) {
        world.goToPay(World.LUCIAS_CARD);
        world.paid(world.placed(0));
        assertThat(world.status(world.placed(0))).isEqualTo("ACTIVATED");
        charged(francs);
    }

    /** At Stripe; pta-invoicing does not know yet. */
    @Given("a client paid Lucia {int} francs")
    public void a_client_paid(int francs) {
        takes_payments();
        world.goToPay(World.LUCIAS_CARD);
        world.onStripesPage(world.placed(0), "card");
        charged(francs);
    }

    /** As they got the same card at the studio meanwhile, it cannot be given. */
    @When("this payment is refunded")
    public void is_refunded() {
        world.calling().body(Map.of("articleId", World.LUCIAS_CARD))
                .put(World.customers("/customers/" + world.client() + "/purchases/at-the-studio")).then().statusCode(200);
        world.stripeTells(world.placed(0), "checkout.session.completed", "paid");
        assertThat(world.status(world.placed(0))).isEqualTo("REFUNDED");
    }

    @Then("the payment is made to Lucia's account")
    public void made_to_her_account() {
        world.payment(world.placed(0), World.LUCIAS_ACCOUNT).then().statusCode(200);
        world.payment(world.placed(0), null).then().statusCode(404);
    }

    @Then("{double} francs go to the platform")
    public void go_to_the_platform(double francs) {
        world.payment(world.placed(0), World.LUCIAS_ACCOUNT).then().body("application_fee_amount", equalTo((int) Math.round(francs * 100)));
    }

    @Then("the client gets {int} francs back")
    public void gets_back(int francs) {
        charged(francs);
        assertThat(world.refunds(world.placed(0))).isEqualTo(1); // the whole payment: no amount is asked
    }

    @Then("the platform gives its {double} francs back")
    public void gives_its_fee_back(double francs) {
        assertThat(world.feeGivenBack(world.placed(0))).isEqualTo((int) Math.round(francs * 100));
    }

    @Given("Lucia offers her bottle to businesses at 16 francs")
    @Given("Lucia sells a pack of exercises")
    public void sells_to_businesses() {
        world.atLucias(); // the bottle and the pack of pta-shopping's and pta-training's examples
    }

    @Given("every exercise of a pack Lucia sells is gone")
    public void sells_an_emptied_pack() {
        sells_to_businesses();
        pack = World.EMPTIED_PACK;
    }

    @Then("its payment is refunded")
    public void its_payment_is_refunded() {
        world.shop().queryParam("buyer", world.buyer()).get("/orders/{id}", world.placed(0)).then().statusCode(200).body("status", equalTo("REFUNDED"));
        assertThat(world.refunds(world.placed(0))).isEqualTo(1);
    }

    @Given("Fabien's business has Lucia's pack")
    public void has_the_pack() {
        sells_to_businesses();
        pays_for_the_pack();
        can_use_it();
    }

    @When("Fabien's business pays for one")
    public void pays_for_a_bottle() {
        world.businessGoesToPay(World.BOTTLE);
        world.paid(world.placed(0));
    }

    @When("Fabien's business pays for it")
    public void pays_for_the_pack() {
        world.opened(world.businessTriesToPay(pack));
        world.paid(world.placed(0));
    }

    @When("it wants to buy it again")
    public void wants_it_again() {
        latestCheckout = World.latestCheckout();
        answer = world.businessTriesToPay(World.LUCIAS_PACK);
    }

    @Then("{int} francs are charged")
    public void charged(int francs) {
        world.payment(world.placed(0), World.LUCIAS_ACCOUNT).then().statusCode(200).body("amount", equalTo(francs * 100), "currency", equalTo("chf"));
    }

    @Then("the bottle waits for his business at Lucia's studio")
    public void waits_for_the_business() {
        world.shop().get("/orders/to-collect").then().statusCode(200)
                .body("find { it.id == '%s' }.buyer".formatted(world.placed(0)), equalTo(world.buyer()));
    }

    @Then("his coaches can use it")
    public void can_use_it() {
        World.calling(world.buyer()).get(World.training("/licences")).then().statusCode(200).body("pack", hasItem(World.LUCIAS_PACK));
        world.shop().queryParam("buyer", world.buyer()).get("/orders/{id}", world.placed(0)).then().statusCode(200).body("status", equalTo("ACTIVATED"));
    }

    @Then("it is refused, before paying")
    public void refused_before_paying() {
        answer.then().statusCode(409).body("code", equalTo("PackHeld"));
        assertThat(World.latestCheckout()).isEqualTo(latestCheckout);
    }
}
