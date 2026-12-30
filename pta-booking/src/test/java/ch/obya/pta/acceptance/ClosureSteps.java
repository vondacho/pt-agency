package ch.obya.pta.acceptance;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.DayOfWeek;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** A client's account is closed, as pta-customer tells it. */
public class ClosureSteps {

    private static final LocalDate MONDAY = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));

    @Inject
    World world;
    @Inject
    PlanningSteps planning;

    /** the client the scenario speaks of, and what pta-booking answered */
    private String client = "Alice";
    private List<Map<String, String>> answered = List.of();
    private String first;

    /** What the other scenarios booked for who closes their account would be cancelled too. */
    @Before("@closed-accounts")
    public void nothing_booked_yet() {
        List.of("Alice", "Bob").forEach(person -> world.business().body(Map.of()).post("/participants/{id}/closure", World.id(person)));
    }

    @Given("a slot is kept for {person} while he pays")
    public void a_slot_is_kept(String person) {
        world.speakOf(world.business().body(training(person)).post("/appointments/holds").then().statusCode(201).extract().<String>path("id"));
    }

    @Given("{person} closed her account yesterday and opened it again")
    @Given("{person} has closed her account")
    public void is_known_to_pta_customer(String person) {
        client = person;
    }

    @Given("she has booked another one starting in a few minutes")
    public void has_booked_another() {
        first = world.session();
        planning.has_booked_a_class_about_to_start(client);
    }

    @When("{person} closes her account")
    @When("{person} closes his account")
    public void closes(String person) {
        client = person;
        world.listen();
        told(Instant.now());
    }

    @When("pta-booking is told again")
    public void told_again() {
        told(Instant.now());
        assertThat(answered).isEmpty();
    }

    @When("pta-booking is told only now of yesterday's closing")
    public void told_late() {
        world.listen();
        told(Instant.now().minus(1, ChronoUnit.DAYS));
    }

    @When("she asks what closing her account cancels")
    public void asks() {
        answered = world.business().get("/participants/{id}/closure", World.id(client)).then().statusCode(200).extract().path("");
    }

    @Then("she is no longer booked in it")
    public void is_no_longer_booked() {
        assertThat(planning.statusOf(client, world.session())).isNull();
        assertThat(world.announced("BookingCancelled", client)).hasSize(1);
    }

    @Then("her pass gets the session back")
    public void gets_it_back() {
        assertThat(world.announced("SubscriptionCredited", client)).singleElement().satisfies(given -> {
            assertThat(given.session()).hasToString(world.session());
            assertThat(given.subscription()).hasToString(World.PASSES.get(client));
            // she gave it up herself: her pass is not usable any longer for it
            assertThat(given.byBusiness()).isNotEqualTo(true);
        });
    }

    @Then("she is not told of each session: the message of the closing says it")
    public void is_not_told_of_each() {
        assertThat(world.announced("ClientNews", client)).isEmpty();
        assertThat(answered).singleElement().satisfies(one -> {
            assertThat(one).containsEntry("title", "Bootcamp").containsEntry("given", "PASS");
            assertThat(LocalDateTime.parse(one.get("start"))).isEqualTo(MONDAY.atTime(18, 0));
        });
    }

    @Then("her pass does not get the session back")
    public void does_not_get_it_back() {
        assertThat(world.announced("SubscriptionCredited", client)).isEmpty();
        assertThat(answered).singleElement().satisfies(one -> assertThat(one).containsEntry("given", "TOO_LATE"));
    }

    @Then("its slot is free again")
    public void its_slot_is_free() {
        world.business().get("/sessions/{id}", world.session()).then().statusCode(404);
        var again = world.business().body(training("Nora")).post("/appointments/holds").then().statusCode(201).extract().<String>path("id");
        world.business().queryParam("participant", World.id("Nora")).delete("/appointments/{id}/hold", again).then().statusCode(204);
    }

    @Then("she is still booked in it")
    public void is_still_booked() {
        assertThat(planning.statusOf(client, world.session())).isEqualTo("DONE");
        assertThat(world.announced("BookingCancelled", client)).isEmpty();
    }

    @Then("she reads both classes, the later one alone giving its session back")
    public void reads_both() {
        assertThat(answered).extracting(one -> one.get("session")).containsExactly(world.session(), first);
        assertThat(answered).extracting(one -> one.get("given")).containsExactly("TOO_LATE", "PASS");
        assertThat(planning.statusOf(client, first)).isEqualTo("DONE");
    }

    @Then("the booking is refused: her account is closed")
    public void is_refused() {
        world.answer().then().statusCode(409).body("code", equalTo("AccountClosed"));
    }

    private void told(Instant before) {
        answered = world.business().body(Map.of("before", before.toString())).post("/participants/{id}/closure", World.id(client))
                .then().statusCode(200).extract().path("");
    }

    /** The same slot as the training paid online of PlanningSteps. */
    private static Map<String, Object> training(String person) {
        return Map.of("article", World.PERSONAL_TRAINING, "format", "REMOTE", "start", MONDAY.plusWeeks(40) + "T18:00:00", "participant", World.id(person));
    }
}
