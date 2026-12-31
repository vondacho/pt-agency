package ch.obya.pta.acceptance;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

import static ch.obya.pta.acceptance.World.as;
import static ch.obya.pta.acceptance.World.programme;
import static ch.obya.pta.acceptance.World.read;
import static ch.obya.pta.acceptance.World.write;
import static org.assertj.core.api.Assertions.assertThat;

/** What Lea has Camille do. */
@ScenarioScope
public class ProgrammeSteps {

    @Inject
    World world;

    private String salsa;
    private String plank;
    private String programme;
    private String template;
    private String another;

    private String create(String customer) {
        return create(customer, "DRAFT");
    }

    @When("Lea writes a programme for Camille and assigns it at once")
    public void writes_and_assigns() {
        programme = create(world.camille(), "ASSIGNED");
    }

    private String create(String customer, String status) {
        salsa = write(world.lucia(), "Salsa", "PRIVATE");
        plank = write(world.lucia(), "Plank", "PRIVATE");
        return as(world.lucia()).body(programme(customer, status, salsa, plank)).post("/programs").then().statusCode(201).extract().path("id");
    }

    private Response change(String status) {
        return as(world.lucia()).body(programme(world.camille(), status, salsa, plank)).put("/programs/{id}", programme);
    }

    private JsonPath followed() {
        return read(world.lucia(), "/customers/{id}/programs/followed", world.camille());
    }

    @Given("Lea has drafted a programme for Camille")
    public void has_drafted() {
        programme = create(world.camille());
    }

    @Then("Camille does not see it")
    public void does_not_see_it() {
        assertThat(followed().getList("")).isEmpty();
    }

    @When("Lea assigns it")
    public void assigns() {
        change("ASSIGNED").then().statusCode(200);
    }

    @Then("Camille follows it, with its exercises")
    public void follows_it() {
        assertThat(followed().getList("program.id")).containsExactly(programme);
        assertThat(followed().getMap("[0].exercises")).containsOnlyKeys(salsa, plank);
    }

    @When("Lea copies a template for Camille")
    public void copies_a_template() {
        template = create(null);
        programme = as(world.lucia()).body(Map.of("customer", world.camille(), "author", "lea")).post("/programs/{id}/copy", template)
                .then().statusCode(201).extract().path("id");
    }

    @Then("Camille has a draft of her own, and the template is unchanged")
    public void a_draft_of_her_own() {
        var hers = read(world.lucia(), "/programs/{id}", programme);
        assertThat(hers.getString("program.customer")).isEqualTo(world.camille());
        assertThat(hers.getString("program.status")).isEqualTo("DRAFT");
        assertThat(as(world.lucia()).queryParam("templates", true).get("/programs").jsonPath().getList("id")).containsExactly(template);
    }

    @Given("Camille follows a programme")
    public void follows_a_programme() {
        has_drafted();
        assigns();
    }

    @When("Lea removes one of its exercises from the library")
    public void removes_one() {
        as(world.lucia()).delete("/exercises/{id}", plank).then().statusCode(204);
    }

    @Then("Camille still follows it, without that exercise")
    public void follows_it_without() {
        assertThat(followed().getList("program.id")).containsExactly(programme);
        assertThat(followed().getMap("[0].exercises")).containsOnlyKeys(salsa);
    }

    @Given("one exercise of Camille's programme is gone from the library")
    public void one_is_gone() {
        follows_a_programme();
        removes_one();
    }

    @When("Lea archives the programme")
    public void archives() {
        world.answered(change("ARCHIVED"));
    }

    @Then("it is archived")
    public void archived() {
        world.answer().then().statusCode(200);
        assertThat(read(world.lucia(), "/programs/{id}", programme).getString("program.status")).isEqualTo("ARCHIVED");
        does_not_see_it();
    }

    @When("Lea adds an exercise of Fabien's to a programme")
    public void adds_another_businesss() {
        has_drafted();
        var his = write(world.fabien(), "Pull-up", "PRIVATE");
        world.answered(as(world.lucia()).body(programme(world.camille(), "DRAFT", salsa, his)).put("/programs/{id}", programme));
    }

    private Response paid(UUID order) {
        return as(world.lucia()).body(Map.of("customer", world.camille(), "order", order)).post("/programs/{id}/sold", template);
    }

    @When("Camille buys the template {string}")
    public void buys(String title) {
        template = create(null);
        assertThat(read(world.lucia(), "/programs/{id}", template).getString("program.title")).isEqualTo(title);
        var order = UUID.randomUUID();
        paid(order).then().statusCode(200);
        world.answered(paid(order));
    }

    @Then("she follows her own copy from today")
    public void follows_her_copy() {
        assertThat(followed().getString("[0].program.id")).isNotEqualTo(template);
        assertThat(followed().getString("[0].program.start")).isEqualTo(LocalDate.now().toString());
    }

    @Then("hearing of the same payment twice gives her one copy only")
    public void one_copy_only() {
        world.answer().then().statusCode(200);
        assertThat(followed().getList("")).hasSize(1);
    }

    @Given("every exercise of a template is gone from the library")
    public void a_template_is_empty() {
        template = create(null);
        List.of(salsa, plank).forEach(e -> as(world.lucia()).delete("/exercises/{id}", e).then().statusCode(204));
    }

    @When("Camille's payment for it arrives")
    public void her_payment_arrives() {
        world.answered(paid(UUID.randomUUID()));
    }

    @Given("so does another client of Lucia's")
    public void another_follows_one() {
        another = UUID.randomUUID().toString();
        create(another, "ASSIGNED");
    }

    @When("pta-training is told that Camille is to be forgotten")
    public void to_be_forgotten() {
        as(world.lucia()).post("/customers/{id}/erasure", world.camille()).then().statusCode(204);
    }

    @Then("nothing written for her is left")
    public void nothing_is_left() {
        assertThat(read(world.lucia(), "/programs?customer={id}", world.camille()).getList("")).isEmpty();
        as(world.lucia()).get("/programs/{id}", programme).then().statusCode(404);
    }

    @Then("the other client still follows theirs")
    public void the_other_still_does() {
        assertThat(read(world.lucia(), "/customers/{id}/programs/followed", another).getList("")).hasSize(1);
    }
}
