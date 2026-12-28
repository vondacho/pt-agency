package ch.obya.pta.acceptance;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.training.application.ExerciseRepository;

import static ch.obya.pta.acceptance.World.as;
import static ch.obya.pta.acceptance.World.library;
import static ch.obya.pta.acceptance.World.read;
import static ch.obya.pta.acceptance.World.rewrite;
import static ch.obya.pta.acceptance.World.write;
import static org.assertj.core.api.Assertions.assertThat;

/** Fabien sells packs to other businesses, Lucia to her clients. */
@ScenarioScope
public class PackSteps {

    @Inject
    World world;
    @Inject
    ExerciseRepository exercises;
    @Inject
    Tenants tenants;

    private String squat;
    private String deadlift;
    private String pack;
    private List<Response> refusals;

    private static Map<String, Object> pack(String status, Object price, String... exercises) {
        var pack = new HashMap<String, Object>(Map.of("title", Map.of("en", "Strength"), "exercises", List.of(exercises),
                "currency", "CHF", "status", status));
        if (price != null) pack.put("price", price);
        return pack;
    }

    /** A pack of two exercises for sale. */
    private void sells(String business, String status) {
        squat = write(business, "Squat", "FOR_SALE");
        deadlift = write(business, "Deadlift", "FOR_SALE");
        pack = as(business).body(pack(status, 29, squat, deadlift)).post("/packs").then().statusCode(201).extract().path("id");
    }

    private Response bought(String buyer) {
        return as(buyer).body(Map.of("pack", pack, "order", UUID.randomUUID())).post("/licences");
    }

    private Response opened(String business) {
        return as(business).body(Map.of("customer", world.camille(), "order", UUID.randomUUID())).post("/packs/{id}/sold", pack);
    }

    private static Response remove(String business, String exercise) {
        return as(business).delete("/exercises/{id}", exercise);
    }

    private List<String> offered(String buyer) {
        return read(buyer, "/marketplace/packs").getList("id");
    }

    private void changed(String status, String... exercises) {
        as(world.fabien()).body(pack(status, 29, exercises)).put("/packs/{id}", pack).then().statusCode(200).extract();
        assertThat(read(world.fabien(), "/packs/{id}", pack).getString("status")).isEqualTo(status);
    }

    @Given("Fabien's pack is on offer")
    @When("Lucia looks at Fabien's pack")
    public void on_offer() {
        sells(world.fabien(), "PUBLISHED");
    }

    @Then("she sees the names of its exercises, not how to do them")
    public void sees_the_names() {
        var items = "find { it.id == '" + pack + "' }.items";
        var offer = read(world.lucia(), "/marketplace/packs");
        assertThat(offer.getList(items + ".name.en")).containsExactly("Squat", "Deadlift");
        assertThat(offer.getMap(items + "[0]")).doesNotContainKeys("instructions", "pictures", "videoUrl");
        as(world.lucia()).get("/exercises/{id}", squat).then().statusCode(404);
    }

    @Given("Lucia bought Fabien's pack")
    @When("Lucia has paid for Fabien's pack")
    public void lucia_bought_it() {
        on_offer();
        bought(world.lucia()).then().statusCode(200);
    }

    @Then("its exercises are in her library, read only")
    public void in_her_library() {
        assertThat(library(world.lucia())).contains(squat, deadlift);
        rewrite(world.lucia(), squat, "Mine", "PRIVATE").then().statusCode(400);
    }

    @Then("Fabien sees that she bought it")
    public void sees_the_sale() {
        assertThat(read(world.fabien(), "/packs/sales").getList("buyer")).containsExactly(world.lucia());
    }

    @When("Camille has paid for Lucia's pack")
    public void camille_paid() {
        sells(world.lucia(), "DRAFT");
        opened(world.lucia()).then().statusCode(200);
    }

    private List<String> hers() {
        return read(world.lucia(), "/customers/{id}/packs", world.camille()).getList("[0].exercises.id");
    }

    @Then("she opens its exercises")
    public void opens_them() {
        assertThat(hers()).containsExactly(squat, deadlift);
    }

    @Then("she keeps them when Lucia takes them out of the pack")
    public void keeps_them() {
        as(world.lucia()).body(pack("DRAFT", 29)).put("/packs/{id}", pack).then().statusCode(200);
        opens_them();
    }

    @When("Fabien withdraws it")
    @When("he withdraws the pack")
    public void withdraws() {
        world.answered(as(world.fabien()).body(pack("WITHDRAWN", 29, squat, deadlift)).put("/packs/{id}", pack));
    }

    @Then("no one else can find it, and Lucia keeps its exercises")
    public void only_lucia_keeps_it() {
        world.answer().then().statusCode(200);
        assertThat(offered("someone-else")).doesNotContain(pack);
        assertThat(library(world.lucia())).contains(squat, deadlift);
    }

    @When("Fabien removes one of its exercises")
    public void removes_one() {
        // withdrawn: what is on offer cannot be removed anyway
        withdraws();
        world.answer().then().statusCode(200);
        world.answered(remove(world.fabien(), squat));
    }

    @Then("it is refused: he can make it private instead")
    public void private_instead() {
        world.answer().then().statusCode(409);
        assertThat(world.answer().jsonPath().getString("code")).isEqualTo("ExerciseSold");
        rewrite(world.fabien(), squat, "Squat", "PRIVATE").then().statusCode(200);
    }

    @Then("Lucia still has it")
    public void lucia_still_has_it() {
        assertThat(library(world.lucia())).contains(squat);
    }

    @When("he makes one of its exercises private, or removes it")
    public void private_or_removed() {
        refusals = List.of(rewrite(world.fabien(), squat, "Squat", "PRIVATE"), rewrite(world.fabien(), squat, "Squat", "SHARED"), remove(world.fabien(), squat));
    }

    @Then("it is refused until he takes it out of the pack or withdraws the pack")
    public void refused_until_out() {
        refusals.forEach(r -> {
            r.then().statusCode(409);
            assertThat(r.jsonPath().getString("code")).isEqualTo("ExerciseOnOffer");
        });
        rewrite(world.fabien(), squat, "Deep squat", "FOR_SALE").then().statusCode(200);
        changed("PUBLISHED", deadlift);
        remove(world.fabien(), squat).then().statusCode(204);
        changed("WITHDRAWN", deadlift);
        rewrite(world.fabien(), deadlift, "Deadlift", "PRIVATE").then().statusCode(200);
    }

    /** As it could happen before it was refused: written in the library directly. */
    @Given("an exercise of Fabien's pack is no longer for sale")
    public void no_longer_for_sale() {
        on_offer();
        tenants.run(TenantId.of(world.fabien()), () -> exercises.remove(UUID.fromString(squat))).await().atMost(Duration.ofSeconds(10));
    }

    @Then("it is withdrawn")
    public void withdrawn() {
        world.answer().then().statusCode(200);
        assertThat(offered(world.lucia())).doesNotContain(pack);
    }

    @Given("every exercise of a pack is gone from the library")
    public void emptied() {
        sells(world.fabien(), "DRAFT");
        remove(world.fabien(), squat).then().statusCode(204);
        remove(world.fabien(), deadlift).then().statusCode(204);
    }

    @When("a payment for it arrives")
    public void a_payment_arrives() {
        world.answered(bought(world.lucia()));
        assertThat(opened(world.fabien()).statusCode()).isEqualTo(world.answer().statusCode());
    }

    /** pta-invoicing refunds on 422 (and 404, 409); on 400 it would ask again. */
    @Then("it is refused for good, so that the payment is refunded")
    public void refused_for_good() {
        world.answer().then().statusCode(422);
        assertThat(world.answer().jsonPath().getString("code")).isEqualTo("NothingLeft");
    }

    @When("Fabien puts on offer a pack with {}")
    public void with_a_mistake(String mistake) {
        var forSale = write(world.fabien(), "Squat", "FOR_SALE");
        world.answered(as(world.fabien()).body(switch (mistake) {
            case "no exercise" -> pack("PUBLISHED", 29);
            case "no price" -> pack("PUBLISHED", null, forSale);
            case "a price of zero" -> pack("PUBLISHED", 0, forSale);
            case "an exercise not for sale" -> pack("PUBLISHED", 29, forSale, write(world.fabien(), "Pull-up", "PRIVATE"));
            default -> throw new IllegalArgumentException(mistake);
        }).post("/packs"));
    }

    @When("Fabien tries to buy his own pack")
    public void buys_his_own() {
        on_offer();
        world.answered(bought(world.fabien()));
    }
}
