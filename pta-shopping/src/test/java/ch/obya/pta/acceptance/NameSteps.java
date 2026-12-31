package ch.obya.pta.acceptance;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static ch.obya.pta.shopping.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;

/** An article's name: there is one, without spaces around. */
@ScenarioScope
public class NameSteps {

    @Inject
    World world;

    private List<String> before = List.of();

    @ParameterType("nothing|spaces")
    public String blank(String how) {
        return "spaces".equals(how) ? "   " : "";
    }

    @When("Lucia creates an article without a name")
    public void creates_without() {
        var article = new HashMap<>(world.article("-", "PRODUCT", Map.of()));
        article.remove("name");
        creates(article);
    }

    @When("Lucia creates an article with an empty name")
    public void creates_with_an_empty_one() {
        creates(called(""));
    }

    @When("Lucia creates an article with spaces for a name")
    public void creates_with_spaces() {
        creates(called("   "));
    }

    @When("Lucia creates an article called {string}")
    public void creates_called(String name) {
        // unique in the business, the spaces still around
        creates(called(name.replace(name.strip(), world.named(name.strip()))));
    }

    @When("Lucia creates another T-shirt, with spaces around its name")
    public void creates_the_same() {
        creates(called("  " + world.named("T-shirt") + " "));
    }

    @When("Lucia renames it to {blank}")
    public void renames(String name) {
        world.answered(as(World.LUCIA).contentType("application/json").body(called(name)).put("/articles/{id}", world.article()));
    }

    @When("Lucia changes only its name, to {blank}")
    public void changes_only_its_name(String name) {
        world.answered(as(World.LUCIA).queryParam("name", name).patch("/articles/{id}", world.article()));
    }

    @When("Lucia changes it without a word about its name")
    public void changes_without() {
        var article = new HashMap<>(world.article("-", "PRODUCT", Map.of()));
        article.remove("name");
        world.change(article);
    }

    @Then("it is refused, as an article needs a name")
    public void refused() {
        var answer = world.answer();
        assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(400);
        // an empty one is refused as soon as it is read, without a code
        if (answer.asString().contains("code")) assertThat(answer.jsonPath().getString("code")).isEqualTo("NameMissing");
    }

    @Then("it is refused, as there is one of that name")
    public void refused_as_taken() {
        assertThat(world.answer().statusCode()).as(world.answer().asString()).isEqualTo(409);
        assertThat(world.answer().jsonPath().getString("code")).isEqualTo("AlreadyExisting");
    }

    @Then("the shop has nothing new")
    public void nothing_new() {
        assertThat(World.shop().getList("id.id", String.class)).containsExactlyInAnyOrderElementsOf(before);
    }

    @Then("it is still called T-shirt")
    public void still_called() {
        assertThat(name(world.article())).isEqualTo(world.named("T-shirt"));
    }

    @Then("it is called {string}")
    public void called_so(String name) {
        assertThat(world.answer().statusCode()).isEqualTo(201);
        assertThat(name(world.answer().path("id"))).isEqualTo(world.named(name));
    }

    private void creates(Map<String, Object> article) {
        before = World.shop().getList("id.id", String.class);
        world.answered(World.create(World.LUCIA, article));
    }

    private Map<String, Object> called(String name) {
        return world.article("-", "PRODUCT", Map.of("name", Map.of("content", name)));
    }

    private String name(String article) {
        return world.read(article).getString("name.content");
    }
}
