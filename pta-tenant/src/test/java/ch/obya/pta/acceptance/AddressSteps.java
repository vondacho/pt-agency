package ch.obya.pta.acceptance;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;

import static org.assertj.core.api.Assertions.assertThat;

/** The addresses of the portals. */
@ScenarioScope
public class AddressSteps {

    @Inject
    World world;

    private final List<List<Response>> both = new ArrayList<>();

    @Given("Studio Nord's site and back office each have an address")
    public void studio_nord_has_addresses() {
        world.registers("studio-nord", Map.of("hosts", List.of(
                World.host(world.address("www"), "WWW"), World.host(world.address("office"), "BACKOFFICE"))));
    }

    @Then("each address leads to Studio Nord, for that portal only")
    public void each_leads_to_it() {
        assertThat(found(world.address("www"), "WWW")).isEqualTo(world.business());
        assertThat(found(world.address("office"), "BACKOFFICE")).isEqualTo(world.business());
        World.at(world.address("www"), "BACKOFFICE").then().statusCode(404);
        World.at(world.address("office"), "WWW").then().statusCode(404);
    }

    @Then("its site's address in capitals and with a port leads to Studio Nord too")
    public void however_written() {
        assertThat(found(world.address("www").toUpperCase(Locale.ROOT) + ":8081", "WWW")).isEqualTo(world.business());
    }

    private static String found(String address, String portal) {
        return World.at(address, portal).then().statusCode(200).extract().path("id");
    }

    @Then("no business is found at an unknown address")
    public void none_is_found() {
        World.at(world.address("nowhere"), "WWW").then().statusCode(404);
    }

    @When("Olga registers \"Copycat\" at the address of Studio Nord's site")
    public void copycat_takes_it() {
        copycat(world.address("www"));
    }

    @When("Olga registers \"Copycat\" with a free address and a taken one")
    public void copycat_takes_one() {
        copycat(world.address("free"), world.address("www"));
    }

    private void copycat(String... addresses) {
        var hosts = java.util.Arrays.stream(addresses).map(a -> World.host(a, "WWW")).toList();
        world.answered(World.put(world.named("copycat"), Map.of("name", "Copycat", "hosts", hosts)));
    }

    @Then("it is refused, and nothing of Copycat is kept")
    public void nothing_is_kept() {
        assertThat(world.answer().statusCode()).isEqualTo(409);
        io.restassured.RestAssured.given().get("/tenants/{id}", world.named("copycat")).then().statusCode(404);
        assertThat(found(world.address("www"), "WWW")).isEqualTo(world.business());
    }

    @Then("she is told which one is taken")
    public void she_is_told_which() {
        assertThat(world.answer().statusCode()).isEqualTo(409);
        assertThat(world.answer().<String>path("detail")).contains(world.address("www")).doesNotContain(world.address("free"));
        assertThat(world.answer().<String>path("code")).isEqualTo("HostTaken");
        assertThat(world.answer().<String>path("values.hosts")).isEqualTo(world.address("www") + " (WWW)");
    }

    @When("two businesses ask for the same address at the same moment")
    public void two_ask() {
        for (int i = 0; i < World.TRIES; i++) {
            var hosts = List.of(World.host(world.address("wanted" + i), "WWW"));
            var one = world.named("one" + i);
            var other = world.named("other" + i);
            both.add(World.atTheSameTime(() -> World.put(one, Map.of("name", "One", "hosts", hosts)),
                    () -> World.put(other, Map.of("name", "Other", "hosts", hosts))));
        }
    }

    @Then("only one gets it")
    public void only_one_gets_it() {
        assertThat(both).hasSize(World.TRIES).allSatisfy(answers ->
                assertThat(answers).extracting(Response::statusCode).containsExactlyInAnyOrder(201, 409));
    }
}
