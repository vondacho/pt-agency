package ch.obya.pta.acceptance;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** Passes and subscriptions offered to someone. */
@ScenarioScope
public class GiftSteps {

    @Inject
    World world;

    private String gift;
    private String payment;

    @Given("the owner gives 1 month for each yearly subscription offered")
    public void rewards_gifts() {
        world.business().body(Map.of("forInvitations", false, "forGifts", Map.of(World.YEARLY, 1))).put("/reward-settings")
                .then().statusCode(200);
    }

    @Given("^(Alice|the owner) offers Carol a (pass|yearly subscription)$")
    public void offers(String who, String what) {
        var giver = new HashMap<String, Object>(who.equals("Alice") ? Map.of("kind", "CUSTOMER", "id", world.speakOf("Alice"))
                : Map.of("kind", "OWNER", "id", "account-1", "name", "François"));
        gift = world.business().body(Map.of("address", world.address("Carol"), "language", "en",
                        "article", what.equals("pass") ? World.CARD : World.YEARLY, "giver", giver))
                .post("/gifts").then().statusCode(201).extract().path("id");
    }

    @When("Alice's payment is received")
    public void is_paid() {
        payment = UUID.randomUUID().toString();
        is_paid_again();
    }

    @When("the same payment is announced again")
    public void is_paid_again() {
        world.business().put("/gifts/{id}/payment/{order}", gift, payment).then().statusCode(200);
    }

    @When("Carol uses it")
    public void uses_it() {
        world.business().body(Map.of("token", world.link("Carol", "gift"), "customer", world.speakOf("Carol")))
                .post("/gifts/acceptance").then().statusCode(200);
    }

    @When("Alice cancels her gift")
    public void cancels() {
        world.answered(world.business().queryParam("giver", world.speakOf("Alice")).delete("/gifts/{id}", gift), "GiftPaid");
    }

    @Then("the owner can cancel it")
    public void the_owner_cancels() {
        world.business().get("/gifts/{id}", gift).then().body("state", equalTo("SENT"));
        world.business().delete("/gifts/{id}", gift).then().statusCode(204);
        world.business().get("/gifts/{id}", gift).then().body("state", equalTo("CANCELLED"));
    }

    @Then("Carol receives nothing")
    public void receives_nothing() {
        assertThat(world.mailsTo("Carol")).isZero();
    }

    @Then("Carol receives one link")
    public void receives_one_link() {
        assertThat(world.mailsTo("Carol")).isEqualTo(1);
        assertThat(world.link("Carol", "gift")).isNotBlank();
    }

    @Then("Carol has 10 sessions to use from today on her new pass")
    public void has_ten() {
        world.speakOf("Carol");
        assertThat(world.subscriptions()).singleElement().satisfies(pass -> {
            assertThat(pass).containsEntry("credits", 10);
            assertThat(World.day(pass, "from")).isEqualTo(LocalDate.now());
        });
    }

    @Then("Alice's own subscription lasts 1 month longer")
    public void lasts_longer() {
        world.speakOf("Alice");
        var end = World.day(world.passSpokenOf(), "to");
        assertThat(world.subscriptions()).hasSize(2).filteredOn(s -> Boolean.TRUE.equals(s.get("reward"))).singleElement().satisfies(more -> {
            assertThat(((Map<?, ?>) more.get("articleId")).get("id")).isEqualTo(World.YEARLY);
            assertThat(World.day(more, "from")).isEqualTo(end.plusDays(1));
            assertThat(World.day(more, "to")).isEqualTo(end.plusDays(1).plusMonths(1).minusDays(1));
        });
    }
}
