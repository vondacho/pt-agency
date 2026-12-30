package ch.obya.pta.acceptance;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import jakarta.inject.Inject;

import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import static org.assertj.core.api.Assertions.assertThat;

/** The business plans its sessions and cancels them; clients hold bookings in them. */
public class PlanningSteps {

    private static final LocalDate MONDAY = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));

    @Inject
    World world;

    @ParameterType("Alice|Bob|Nora|Emma")
    public String person(String name) {
        return name;
    }

    // --- what is planned, and booked

    @Given("{person} has booked Monday's class with her pass")
    public void has_booked_mondays_class(String person) {
        world.plan(List.of(MONDAY), "18:00", "19:00", 10);
        booked(person, world.session());
    }

    @Given("{person} has booked Monday's class, which has a single seat")
    public void has_booked_the_only_seat(String person) {
        world.plan(List.of(MONDAY), "18:00", "19:00", 1);
        booked(person, world.session());
    }

    @Given("{person} is on its waiting list")
    public void waits(String person) {
        world.book(person, world.session()).then().statusCode(201);
        assertThat(statusOf(person, world.session())).isEqualTo("WAITING");
    }

    @Given("{person} has booked a class starting in a few minutes with her pass")
    public void has_booked_a_class_about_to_start(String person) {
        var start = LocalDateTime.now().plusMinutes(5).truncatedTo(ChronoUnit.MINUTES);
        world.plan(List.of(start.toLocalDate()), start.toLocalTime().toString(), "23:59:59", 10);
        booked(person, world.session());
    }

    @Given("{person} and {person} have booked today's class with their passes")
    public void have_booked_todays_class(String one, String other) {
        // begun at midnight: whatever the time, it has started
        world.plan(List.of(LocalDate.now()), "00:00", "23:59:59", 10);
        booked(one, world.session());
        booked(other, world.session());
    }

    @Given("{person} has booked the next three classes of a weekly series")
    public void has_booked_a_series(String person) {
        world.plan(IntStream.range(0, 3).mapToObj(MONDAY::plusWeeks).toList(), "18:00", "19:00", 10);
        world.sessions().forEach(session -> booked(person, session));
    }

    @Given("{person} has paid online for his personal training")
    public void has_paid_for_personal_training(String person) {
        var held = world.business().body(Map.of("article", World.PERSONAL_TRAINING, "format", "REMOTE",
                        "start", MONDAY.plusWeeks(40) + "T18:00:00", "participant", World.id(person)))
                .post("/appointments/holds").then().statusCode(201).extract().<String>path("id");
        world.business().body(Map.of("participant", World.id(person), "payment", "order-of-" + person))
                .post("/appointments/{id}/confirm", held).then().statusCode(200);
        world.speakOf(held);
    }

    @Given("{person} can no longer cancel it herself")
    public void can_no_longer_cancel(String person) {
        world.business().delete("/sessions/{id}/bookings/{person}", world.session(), World.id(person)).then().statusCode(422);
    }

    @Given("{person} was marked as having come, and {person} was not")
    public void came(String present, String absent) {
        world.business().body(Map.of("attendance", "ATTENDED"))
                .put("/sessions/{id}/bookings/{person}/attendance", world.session(), World.id(present)).then().statusCode(200);
    }

    // --- the business cancels

    @When("the business cancels Monday's class")
    @When("the business cancels today's class")
    @When("the business cancels his personal training")
    @When("the business cancels it")
    public void cancels() {
        world.listen();
        world.business().delete("/sessions/{id}", world.session()).then().statusCode(204);
    }

    @When("the business cancels the second one and those after")
    public void cancels_the_rest() {
        world.listen();
        world.business().queryParam("following", true).delete("/sessions/{id}", world.sessions().get(1)).then().statusCode(204);
    }

    // --- what comes of it

    @Then("{person} gets her session back on her pass")
    public void gets_the_session_back(String person) {
        assertThat(world.announced("SubscriptionCredited", person)).singleElement().satisfies(given -> {
            assertThat(given.session()).hasToString(world.session());
            assertThat(given.subscription()).hasToString(World.PASSES.get(person));
            // pta-customer then lets the pass be used a little longer
            assertThat(given.byBusiness()).isTrue();
        });
    }

    @Then("only {person} gets her session back")
    public void only_one_gets_it_back(String person) {
        gets_the_session_back(person);
        assertThat(World.PEOPLE.keySet()).filteredOn(other -> !other.equals(person))
                .allSatisfy(other -> assertThat(world.announced("SubscriptionCredited", other)).isEmpty());
    }

    @Then("{person} gets two sessions back")
    public void gets_two_back(String person) {
        assertThat(world.announced("SubscriptionCredited", person)).extracting(given -> given.session().toString())
                .containsExactlyInAnyOrderElementsOf(world.sessions().subList(1, 3));
    }

    @Then("she is still booked in the first one")
    public void is_still_booked_in_the_first() {
        assertThat(statusOf("Alice", world.session())).isEqualTo("DONE");
    }

    @Then("{person}'s payment is refunded")
    public void is_refunded(String person) {
        assertThat(world.announced("PaidBookingCancelled", person)).singleElement()
                .satisfies(refund -> assertThat(refund.payment()).isEqualTo("order-of-" + person));
    }

    @Then("{person} is neither booked nor charged")
    public void is_neither_booked_nor_charged(String person) {
        assertThat(world.announced("SessionBooked", person)).isEmpty();
        assertThat(world.announced("SubscriptionCharged", person)).isEmpty();
    }

    @Then("the class is no longer planned")
    public void is_no_longer_planned() {
        world.business().get("/sessions/{id}", world.session()).then().statusCode(404);
    }

    private void booked(String person, String session) {
        world.book(person, session).then().statusCode(201);
        assertThat(statusOf(person, session)).isEqualTo("DONE");
    }

    String statusOf(String person, String session) {
        return world.business().get("/sessions/{id}/bookings", session).then().statusCode(200)
                .extract().path("find { it.participant.id == '%s' }?.status".formatted(World.id(person)));
    }
}
