package ch.obya.pta.acceptance;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static org.assertj.core.api.Assertions.assertThat;

/** Olga registers and suspends businesses; Lucia words hers. */
@ScenarioScope
public class RegisteringSteps {

    @Inject
    World world;

    private Map<String, Object> asLuciaReadIt;

    @When("Olga registers \"Studio Nord\", paid in euros, speaking German and English")
    public void registers_studio_nord() {
        world.registers("studio-nord", Map.of("name", "Studio Nord", "currency", "eur", "brand", Map.of("languages", List.of("de", "en"))));
    }

    @Then("it is open, and its site speaks German first")
    public void it_is_open() {
        var studio = World.read(world.business());
        assertThat(studio.getString("status")).isEqualTo("ACTIVE");
        assertThat(studio.getString("currency")).isEqualTo("EUR");
        assertThat(studio.getString("brand.defaultLanguage")).isEqualTo("de");
        assertThat(studio.getList("brand.languages")).asList().containsExactly("de", "en");
    }

    @When("Olga registers a business by its name only")
    public void registers_by_its_name() {
        world.registers("just-a-name", Map.of());
    }

    @Then("it is paid in francs and speaks the platform's five languages")
    public void it_has_the_platforms_choices() {
        var one = World.read(world.business());
        assertThat(one.getString("currency")).isEqualTo("CHF");
        assertThat(one.getList("brand.languages")).asList().containsExactlyInAnyOrder("fr", "en", "es", "pt", "de");
    }

    @When("Olga suspends Lucia's business")
    public void suspends_lucias_business() {
        suspends(world.luciasBusiness());
    }

    private static void suspends(String business) {
        Map<String, Object> read = World.read(business).getMap("");
        read.put("status", "SUSPENDED");
        World.put(business, read).then().statusCode(200);
    }

    @Then("the portals are told that it is suspended")
    public void the_portals_are_told() {
        assertThat(World.at(world.address("lucia"), "WWW").then().statusCode(200).extract().<String>path("status")).isEqualTo("SUSPENDED");
    }

    @Given("Lucia is rewording her site")
    public void lucia_is_rewording_her_site() {
        asLuciaReadIt = World.read(world.luciasBusiness()).getMap("");
    }

    /** Lucia's back office saves the business as it read it, with her words; when it changed meanwhile, it reads it again. */
    @When("Olga suspends her business, then Lucia saves")
    public void olga_suspends_then_lucia_saves() {
        suspends(world.business());
        var saved = World.put(world.business(), reworded(asLuciaReadIt));
        if (saved.statusCode() == 412) {
            assertThat(saved.<String>path("detail")).contains("changed meanwhile");
            saved = World.put(world.business(), reworded(World.read(world.business()).getMap("")));
        }
        assertThat(saved.statusCode()).isEqualTo(200);
    }

    private static Map<String, Object> reworded(Map<String, Object> business) {
        var words = new HashMap<>(business);
        words.put("brand", Map.of("languages", List.of("fr"), "tagline", Map.of("fr", "Dansez tous les jours")));
        return words;
    }

    @Then("her business is still suspended")
    public void it_is_still_suspended() {
        assertThat(World.read(world.business()).getString("status")).isEqualTo("SUSPENDED");
    }

    @Then("her new words are kept")
    public void her_words_are_kept() {
        assertThat(World.read(world.business()).getString("brand.tagline.fr")).isEqualTo("Dansez tous les jours");
    }

    @When("^Olga registers a business with (.+)$")
    public void registers_with_a_mistake(String mistake) {
        var id = world.named("mistaken");
        var body = new HashMap<String, Object>(Map.of("name", "Mistaken"));
        switch (mistake) {
            case "no name" -> body.remove("name");
            case "a short name that has spaces" -> id = "studio nord";
            case "a language the platform does not speak" -> body.put("brand", Map.of("languages", List.of("it")));
            case "a first language that is not one of its own" -> body.put("brand", Map.of("languages", List.of("fr"), "defaultLanguage", "de"));
            case "a currency that is not a three-letter code" -> body.put("currency", "euro");
            case "an empty address among its addresses" -> body.put("hosts", Arrays.asList(World.host(world.address("www"), "WWW"), null));
            case "an address that cannot exist, like \"a..b\"" -> body.put("hosts", List.of(World.host("a..b", "WWW")));
            case "a link that is not a web address" -> body.put("brand", Map.of("links", Map.of("Instagram", "javascript:alert(1)")));
            default -> throw new IllegalArgumentException(mistake);
        }
        world.answered(World.put(id, body));
    }

    @Then("it is refused, and she is told why")
    public void it_is_refused() {
        assertThat(world.answer().statusCode()).isEqualTo(400);
        assertThat(world.answer().<String>path("detail")).isNotBlank();
    }
}
