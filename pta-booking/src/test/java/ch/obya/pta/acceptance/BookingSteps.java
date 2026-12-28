package ch.obya.pta.acceptance;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import jakarta.inject.Inject;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;

/** Clients book. */
public class BookingSteps {

    @Inject
    World world;

    @When("{person} books Monday's class")
    public void books(String person) {
        world.plan(List.of(LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY))), "18:00", "19:00", 10);
        world.listen();
        world.answered(world.book(person, world.session()));
    }

    @Then("{person} is booked in it")
    public void is_booked(String person) {
        world.answer().then().statusCode(201);
        assertThat(world.announced("SessionBooked", person)).hasSize(1);
    }

    @Then("the session is taken from her pass")
    public void the_pass_pays() {
        assertThat(world.announced("SubscriptionCharged", "Alice")).singleElement()
                .satisfies(charge -> assertThat(charge.subscription()).hasToString(World.PASSES.get("Alice")));
    }

    @Then("the booking is refused: he has no pass for it")
    public void refused_without_a_pass() {
        world.answer().then().statusCode(422).body("code", equalTo("NoActiveSubscription"));
    }

    @Then("the booking is refused for now")
    public void refused_for_now() {
        world.answer().then().statusCode(502).body("code", equalTo("ServiceUnavailable"));
    }

    @Then("nobody is booked in the class")
    public void nobody_is_booked() {
        world.business().get("/sessions/{id}/bookings", world.session()).then().statusCode(200).body("", empty());
    }
}
