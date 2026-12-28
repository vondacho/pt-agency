package ch.obya.pta.acceptance;

import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static ch.obya.pta.acceptance.World.FRANCOIS;
import static ch.obya.pta.acceptance.World.LUISA;
import static ch.obya.pta.acceptance.World.TODAY;
import static ch.obya.pta.acceptance.World.days;
import static ch.obya.pta.shopping.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** When an article is sold, and under which name and price. */
@ScenarioScope
public class OnSaleSteps {

    @Inject
    World world;

    /** Two at the same moment may happen to follow each other: they are tried as many times. */
    static final int TIMES = 10;

    private String other;
    private Map<String, Object> before;

    @Given("a pass sold from last week to next week")
    public void sold_now() {
        world.sells("Season pass", "PASS", Map.of("validity", days(TODAY.minusWeeks(1), TODAY.plusWeeks(1))));
    }

    @Given("a pass sold from next week, and another sold until last week")
    public void not_yet_and_no_longer() {
        other = world.sells("Winter pass", "PASS", Map.of("validity", days(TODAY.plusWeeks(1), null)));
        world.sells("Autumn pass", "PASS", Map.of("validity", days(TODAY.minusWeeks(10), TODAY.minusWeeks(1))));
    }

    @Given("the monthly pass is on sale")
    public void the_monthly_pass() {
        world.sells("Monthly pass", "SUBSCRIPTION", Map.of());
        is_on_sale();
    }

    @Given("a pass whose sale ended last month")
    public void ended() {
        world.sells("Old pass", "PASS", Map.of("validity", days(TODAY.minusMonths(6), TODAY.minusMonths(1))));
        before = world.read(world.article()).getMap("validity");
    }

    @Given("a pass to be sold from next month")
    public void coming() {
        world.sells("New pass", "PASS", Map.of("validity", days(TODAY.plusMonths(1), null)));
    }

    @Given("Luisa sells {string}")
    public void sells(String name) {
        world.sells(name, "PASS", Map.of());
    }

    @Given("Luisa closed {string}")
    public void closed(String name) {
        sells(name);
        closes();
    }

    @When("Luisa closes it")
    public void closes() {
        as(LUISA).delete("/articles/{id}", world.article()).then().statusCode(204);
    }

    @When("she creates another article named {string}")
    public void creates_another(String name) {
        world.answered(World.create(LUISA, world.article(name, "PASS", Map.of())));
    }

    @When("François creates an article named {string}")
    public void another_business_creates(String name) {
        world.answered(World.create(FRANCOIS, world.article(name, "PASS", Map.of())));
    }

    @When("Luisa creates {string} in two tabs at the same time")
    public void creates_twice(String name) {
        for (int i = 0; i < TIMES; i++) {
            var article = world.article(name + " " + i, "PASS", Map.of());
            World.atTheSameTime(() -> World.create(LUISA, article), () -> World.create(LUISA, article))
                    .forEach(r -> assertThat(r.statusCode()).isIn(201, 409));
        }
    }

    @When("Luisa creates a pass at {int} francs")
    public void creates_at(int price) {
        world.answered(World.create(LUISA, world.article("Cheap pass", "PASS", Map.of("price", Map.of("value", price)))));
    }

    @Then("it is on sale")
    public void is_on_sale() {
        assertThat(World.onSale(world.article())).isTrue();
    }

    @Then("it is no longer on sale, from now on")
    public void is_not_on_sale() {
        assertThat(World.onSale(world.article())).isFalse();
    }

    @Then("neither is on sale")
    public void neither_is_on_sale() {
        is_not_on_sale();
        assertThat(World.onSale(other)).isFalse();
    }

    @Then("the owner still finds both among the articles")
    public void both_are_listed() {
        assertThat(as(LUISA).get("/articles").then().statusCode(200).extract().jsonPath().getList("id.id")).contains(world.article(), other);
    }

    @Then("those who hold it can still see what it is")
    public void can_still_be_read() {
        assertThat(world.read(world.article()).getString("name.content")).isEqualTo(world.named("Monthly pass"));
    }

    @Then("it is still not on sale")
    public void is_still_not_on_sale() {
        is_not_on_sale();
        assertThat(world.read(world.article()).<String, Object>getMap("validity")).isEqualTo(before);
    }

    @Then("it will not be on sale next month")
    public void never_on_sale() {
        is_not_on_sale();
        assertThat(world.read(world.article()).getString("validity.to")).isNotNull().isLessThan(TODAY.toString());
    }

    @Then("it is created")
    public void is_created() {
        world.answer().then().statusCode(201);
    }

    @Then("it is refused, as the name is taken")
    public void refused_as_taken() {
        world.answer().then().statusCode(409).body("code", equalTo("AlreadyExisting"));
    }

    @Then("there is one {string}")
    public void there_is_one(String name) {
        for (int i = 0; i < TIMES; i++) {
            var listed = as(LUISA).queryParam("name", "eq:" + world.named(name + " " + i).toLowerCase().replaceFirst("z", "Z"))
                    .get("/articles").then().statusCode(200).extract().jsonPath().getList("id.id");
            assertThat(listed).hasSize(1);
        }
    }

    @Then("it is refused")
    public void refused() {
        world.answer().then().statusCode(400);
    }
}
