package ch.obya.pta.acceptance;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;

import ch.obya.pta.booking.Tenancy;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/** Coaches start working for the business, and leave it. */
@ScenarioScope
public class TeamSteps {

    private static final LocalDate TODAY = LocalDate.now();

    @Inject
    World world;

    /** each scenario its own coach: the others' sessions are not theirs */
    private final String account = "acct-" + UUID.randomUUID();
    private String instructor;
    private final List<String> toCome = new ArrayList<>();
    private String yesterdays;
    private String atLucias;

    @Given("Nina coaches for Fabien")
    @When("Nina starts coaching for Fabien")
    @When("she starts again")
    public void starts() {
        instructor = start(Tenancy.FABIEN).then().statusCode(201).extract().path("id");
    }

    @When("she is added once more")
    public void is_added_again() {
        assertThat(start(Tenancy.FABIEN).then().statusCode(200).extract().<String>path("id")).isEqualTo(instructor);
    }

    @Given("Nina coaches for Fabien and for Lucia")
    public void coaches_for_both() {
        starts();
        atLucias = start(Tenancy.LUCIA).then().statusCode(201).extract().path("id");
    }

    @Given("Nina led yesterday's class, and leads two to come")
    public void leads() {
        starts();
        yesterdays = led(TODAY.minusDays(1));
        toCome.addAll(List.of(led(TODAY.plusDays(50)), led(TODAY.plusDays(51))));
    }

    @Given("Tom is an instructor without an account, who leads two sessions to come")
    public void without_an_account() {
        instructor = UUID.randomUUID().toString();
        world.business().body(Map.of("name", "Tom")).put("/instructors/{id}", instructor).then().statusCode(201);
        toCome.addAll(List.of(led(TODAY.plusDays(50)), led(TODAY.plusDays(51))));
    }

    @When("he is given an account")
    public void is_given_an_account() {
        assertThat(world.business().body(Map.of("name", "Someone", "account", account, "instructor", instructor)).post("/instructors")
                .then().statusCode(201).extract().<String>path("name")).isEqualTo("Tom");
    }

    @Given("Nina takes appointments")
    public void takes_appointments() {
        starts();
        // around the clock: she is free when the others are not
        world.business().body(Map.of("week", Arrays.stream(DayOfWeek.values()).map(d -> Map.of("day", d, "from", "02:00", "to", "04:00")).toList()))
                .put("/instructors/{id}/availability", instructor).then().statusCode(200);
        assertThat(offered()).contains(instructor);
    }

    @When("she leaves")
    @Given("she left")
    public void leaves() {
        var said = world.business().get("/instructors/{id}/departure", instructor).then().statusCode(200).extract().<Integer>path("sessions");
        assertThat(said).isEqualTo(toCome.size());
        assertThat(world.business().post("/instructors/{id}/departure", instructor).then().statusCode(200).extract().<Integer>path("sessions"))
                .isEqualTo(said);
        // asked again, it is done already
        assertThat(world.business().post("/instructors/{id}/departure", instructor).then().statusCode(200).extract().<Integer>path("sessions")).isZero();
    }

    @Then("sessions can be given to her")
    public void can_lead() {
        assertThat(leaderOf(led(TODAY.plusDays(50)))).isEqualTo("Nina");
        toCome.clear();
    }

    @Then("she is there once")
    public void is_there_once() {
        assertThat(world.business().get("/instructors/accounts").then().statusCode(200).extract().<List<String>>path("findAll { it.account == '%s' }.id".formatted(account)))
                .containsExactly(instructor);
        assertThat(world.business().get("/instructors").then().statusCode(200).extract().<List<String>>path("id")).containsOnlyOnce(instructor);
    }

    @Then("he still leads them, under his account")
    public void still_leads() {
        assertThat(toCome).allSatisfy(session -> assertThat(leaderOf(session)).isEqualTo("Tom"));
        assertThat(engagements()).containsExactly(Tenancy.FABIEN);
    }

    @Then("her two sessions to come are still planned, with nobody to lead them")
    public void nobody_leads_them() {
        assertThat(toCome).hasSize(2).allSatisfy(session -> assertThat(leaderOf(session)).isNull());
    }

    @Then("yesterday's class still names her")
    @Then("yesterday's class is hers")
    public void past_names_her() {
        assertThat(leaderOf(yesterdays)).isEqualTo("Nina");
        assertThat(world.business().queryParam("from", TODAY.minusDays(1).toString()).queryParam("to", TODAY.minusDays(1).toString()).get("/sessions")
                .then().statusCode(200).extract().<String>path("find { it.id == '%s' }.instructor".formatted(yesterdays))).isEqualTo("Nina");
    }

    @Then("no session can be given to her any more")
    public void leads_nothing_more() {
        assertThat(world.business().get("/instructors").then().extract().<List<String>>path("id")).doesNotContain(instructor);
        world.business().body(Map.of("instructorId", instructor)).put("/sessions/{id}/instructor", toCome.getFirst()).then().statusCode(400);
    }

    @Then("she only coaches for Lucia")
    public void only_lucia() {
        assertThat(engagements()).containsExactly(Tenancy.LUCIA);
    }

    @Then("no appointment is offered with her")
    public void no_appointment() {
        assertThat(offered()).doesNotContain(instructor);
    }

    /** The other scenarios count what is planned. */
    @After
    public void forget() {
        if (yesterdays != null) toCome.add(yesterdays);
        toCome.forEach(session -> world.business().delete("/sessions/{id}", session));
        if (instructor != null) world.business().post("/instructors/{id}/departure", instructor);
        if (instructor != null) world.business().delete("/instructors/{id}", instructor);
        if (atLucias != null) Tenancy.as(Tenancy.LUCIA).delete("/instructors/{id}", atLucias);
    }

    private Response start(String business) {
        return Tenancy.as(business).contentType("application/json").body(Map.of("name", "Nina", "account", account)).post("/instructors");
    }

    private String led(LocalDate day) {
        var session = new HashMap<String, Object>(Map.of("articleId", World.BOOTCAMP, "title", "Bootcamp", "start", "05:00", "stop", "05:30",
                "location", "City park", "maxSeats", 10, "day", day.toString(), "instructorId", instructor));
        return world.business().body(session).post("/sessions").then().statusCode(201).extract().path("id");
    }

    private String leaderOf(String session) {
        return world.business().get("/sessions/{id}/details", session).then().statusCode(200).extract().path("instructor?.name");
    }

    private List<String> engagements() {
        return given().queryParam("account", account).get("/platform/instructors").then().statusCode(200).extract().path("business");
    }

    private List<String> offered() {
        return world.business().queryParams(Map.of("article", World.PERSONAL_TRAINING, "format", "REMOTE", "from", TODAY.plusDays(3).toString(),
                "to", TODAY.plusDays(9).toString())).get("/appointments/slots").then().statusCode(200).extract().path("instructor");
    }
}
