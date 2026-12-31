package ch.obya.pta.acceptance;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;

import ch.obya.pta.invoicing.Tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** What a client may buy, and what is refused before any payment. */
@ScenarioScope
public class BuyingSteps {

    @Inject
    World world;

    private String article;
    private String latestCheckout;
    private Response answer;

    @Given("the group card costs 220 francs")
    public void the_group_card() {
        article = World.CARD; // at the price of pta-shopping's example
    }

    @Given("Alice holds the unlimited pass")
    public void holds_the_unlimited_pass() {
        bought(World.UNLIMITED_PASS);
    }

    @Given("Bob has been a client before")
    public void has_been_a_client() {
        bought(World.CARD);
    }

    @Given("Alice bought the video course")
    public void bought_the_video_course() {
        bought(World.VIDEO_COURSE);
    }

    private void bought(String article) {
        this.article = article;
        world.goToPay(article);
        world.paid(world.placed(0));
        assertThat(world.status(world.placed(0))).isEqualTo("ACTIVATED");
    }

    @Given("the T-shirt is sold out")
    public void the_t_shirt_is_sold_out() {
        world.atLucias();
        article = World.T_SHIRT; // sold out in pta-shopping's example
    }

    @When("Alice goes to pay for it")
    public void goes_to_pay() {
        world.goToPay(article);
    }

    @When("she/Alice wants to buy it( again)")
    public void wants_to_buy() {
        latestCheckout = World.latestCheckout();
        answer = world.tryToPay(article);
    }

    @When("he wants to buy the trial week")
    public void wants_to_buy_the_trial() {
        article = World.TRIAL_WEEK;
        wants_to_buy();
    }

    @Given("Emma's account is closed")
    public void the_account_is_closed() {
        world.clientIs("20000000-0000-0000-0000-00000000000f"); // in pta-customer's example
    }

    @When("she goes to pay for the group card")
    public void pays_for_the_card() {
        article = World.CARD;
        wants_to_buy();
    }

    @When("she goes to pay for the video course")
    public void pays_for_the_course() {
        article = World.VIDEO_COURSE;
        wants_to_buy();
    }

    @When("she goes to pay for a personal training")
    public void pays_for_a_training() {
        latestCheckout = World.latestCheckout();
        answer = world.tryToPayTheSession();
    }

    @Then("it is refused, as her account is closed")
    public void refused_as_closed() {
        refused("AccountClosed");
    }

    @Then("Stripe asks her for {int} francs")
    public void stripe_asks(int francs) {
        world.payment(world.placed(0), null).then().statusCode(200).body("amount", equalTo(francs * 100), "currency", equalTo("chf"));
    }

    @Then("it is refused, as she holds it already")
    public void refused_as_held() {
        refused("AlreadyHeld");
    }

    @Then("it is refused, as it is for newcomers")
    public void refused_as_for_newcomers() {
        refused("TrialForNewcomers");
    }

    @Then("it is refused, as it is sold out")
    public void refused_as_sold_out() {
        refused("SoldOut");
    }

    @Then("it is refused, as it is hers already")
    public void refused_as_bought() {
        refused("AlreadyBought");
    }

    private void refused(String why) {
        answer.then().statusCode(409).body("code", equalTo(why));
        nothing_is_asked();
    }

    @Then("nothing is asked of Stripe")
    public void nothing_is_asked() {
        assertThat(World.latestCheckout()).isEqualTo(latestCheckout);
    }

    @Given("a demo business")
    public void a_demo_business() {
        Tenancy.as(DEMO).get("/payments/account").then().statusCode(200).body("demo", equalTo(true));
    }

    @Then("its shop does not offer to pay online")
    public void the_demo_shop_does_not_offer() {
        Tenancy.as(DEMO).get("/checkouts/availability").then().statusCode(200).body("available", equalTo(false));
    }

    @Then("a payment is refused")
    public void the_demo_shop_refuses() {
        latestCheckout = World.latestCheckout();
        article = World.CARD;
        answer = Tenancy.as(DEMO).contentType("application/json").body(java.util.Map.of("customer", world.client(), "article", article,
                "successUrl", "http://demo.test/ok", "cancelUrl", "http://demo.test/no")).post("/checkouts");
        refused("DemoBusiness");
    }

    /** The demo business of pta-tenant's examples. */
    private static final String DEMO = "demo-studio";
}
