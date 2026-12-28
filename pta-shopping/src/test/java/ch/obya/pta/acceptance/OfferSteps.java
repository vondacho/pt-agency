package ch.obya.pta.acceptance;

import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.path.json.JsonPath;

import static ch.obya.pta.acceptance.World.FRANCOIS;
import static ch.obya.pta.acceptance.World.LUISA;
import static ch.obya.pta.acceptance.World.TODAY;
import static ch.obya.pta.acceptance.World.days;
import static ch.obya.pta.shopping.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;

/** What Luisa offers to the other businesses, as François sees it. */
@ScenarioScope
public class OfferSteps {

    @Inject
    World world;

    private static final String ADDRESS = "https://vimeo.com/424242";

    @Given("Luisa offers her bottle to businesses at {int} francs")
    public void offers_her_bottle(int price) {
        world.sells("Bottle", "PRODUCT", Map.of("market", Map.of("clients", true, "businessPrice", price)));
    }

    @Given("Luisa offers a crate of bottles to businesses only")
    public void offers_to_businesses_only() {
        world.sells("Crate of bottles", "PRODUCT", Map.of("market", Map.of("clients", false, "businessPrice", 180)));
    }

    @Given("Luisa offers a digital product that holds nothing")
    public void offers_nothing_to_open() {
        world.sells("Warm-up video", "DIGITAL", Map.of("market", Map.of("clients", true, "businessPrice", 40)));
    }

    @Given("Luisa offers a warm-up video to businesses")
    public void offers_a_video() {
        offers_nothing_to_open();
        World.addLink(world.article(), "The warm-up", ADDRESS).then().statusCode(201);
    }

    @Given("Luisa offers a product whose sale has ended")
    public void offers_no_longer() {
        world.sells("Bottle", "PRODUCT", Map.of("market", Map.of("clients", true, "businessPrice", 16),
                "validity", days(TODAY.minusMonths(6), TODAY.minusDays(1))));
    }

    @Then("François sees it at {int} francs, sold by Luisa")
    public void sees_it_at(int price) {
        assertThat(seenBy(FRANCOIS).getDouble(it("price"))).isEqualTo(price);
        assertThat(seenBy(FRANCOIS).getString(it("seller"))).isEqualTo(LUISA);
    }

    @Then("François sees it")
    public void sees_it() {
        assertThat(seenBy(FRANCOIS).getList("id")).contains(world.article());
    }

    @Then("François does not see it")
    public void does_not_see_it() {
        assertThat(seenBy(FRANCOIS).getList("id")).doesNotContain(world.article());
    }

    @Then("Luisa does not see it among the offers made to her")
    public void the_seller_does_not_see_it() {
        assertThat(seenBy(LUISA).getList("id")).doesNotContain(world.article());
    }

    @Then("it is marked as not for her clients")
    public void not_for_clients() {
        assertThat(world.read(world.article()).getBoolean("market.clients")).isFalse();
    }

    @Then("François sees the video's title, but not its address")
    public void sees_the_title_only() {
        assertThat(seenBy(FRANCOIS).getList(it("holds"))).containsExactly("The warm-up");
        assertThat(seenBy(FRANCOIS).prettify()).doesNotContain(ADDRESS);
    }

    private static JsonPath seenBy(String business) {
        return as(business).get("/articles/offers").then().statusCode(200).extract().jsonPath();
    }

    private String it(String what) {
        return "find { it.id == '%s' }.%s".formatted(world.article(), what);
    }
}
