package ch.obya.pta.acceptance;

import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.quarkiverse.cucumber.ScenarioScope;

import static ch.obya.pta.acceptance.World.LUCIA;
import static ch.obya.pta.acceptance.World.tags;
import static ch.obya.pta.shopping.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;

/** Which sessions a pass or card opens, and what personal training costs. */
@ScenarioScope
public class PassSteps {

    @Inject
    World world;

    private String card;

    @Given("the group card opens group classes")
    public void the_group_card() {
        card = card("Group card", "SESSION", "COURSE");
    }

    @Given("a class with the theme {string}")
    public void a_class_with_a_theme(String theme) {
        world.sells("Evening class", "SESSION", Map.of("profile", tags("SESSION", "COURSE", theme.toUpperCase())));
    }

    @Given("personal training costs {int} francs at home and {int} remotely")
    public void personal_training_costs(int atHome, int remotely) {
        world.sells("Personal training", "SESSION", Map.of("profile", tags("SESSION", "PERSONAL_TRAINING"), "appointment",
                Map.of("durationMinutes", 60, "maxPeople", 1, "equipmentIncluded", false, "formats", List.of(
                        Map.of("format", "HOME", "price", atHome), Map.of("format", "REMOTE", "price", remotely)))));
    }

    @Then("it opens the bootcamp")
    public void opens_the_bootcamp() {
        world.sells("Bootcamp", "SESSION", Map.of("profile", tags("SESSION", "COURSE")));
        assertThat(opening()).contains(card);
    }

    @Then("it does not open personal training")
    public void does_not_open_personal_training() {
        world.sells("Personal training", "SESSION", Map.of("profile", tags("SESSION", "PERSONAL_TRAINING")));
        assertThat(opening()).doesNotContain(card);
    }

    @Then("Lucia's card, which includes Zumba, opens it")
    public void a_card_with_the_theme_opens() {
        var zumba = card("Zumba card", "SESSION", "COURSE", "ZUMBA");
        assertThat(opening()).contains(zumba);
    }

    @Then("a card for group classes without this theme does not")
    public void a_card_without_the_theme_does_not() {
        var group = card("Group card", "SESSION", "COURSE");
        assertThat(opening()).doesNotContain(group);
    }

    @Then("both prices are shown, for one hour")
    public void both_prices() {
        var service = world.read(world.article());
        assertThat(service.getInt("appointment.durationMinutes")).isEqualTo(60);
        assertThat(service.getList("appointment.formats.format")).containsExactly("HOME", "REMOTE");
        assertThat(service.getList("appointment.formats.price", Double.class)).containsExactly(110.0, 70.0);
    }

    private String card(String name, String... opens) {
        return World.create(LUCIA, world.article(name, "PASS", Map.of("grants", tags(opens)))).then().statusCode(201).extract().path("id");
    }

    /** The passes that open the article the scenario speaks of. */
    private List<String> opening() {
        return as(LUCIA).get("/articles/{id}/subscriptions", world.article()).then().statusCode(200).extract().jsonPath().getList("id");
    }
}
