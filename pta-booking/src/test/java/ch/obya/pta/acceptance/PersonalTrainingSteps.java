package ch.obya.pta.acceptance;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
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

import ch.obya.pta.booking.Tenancy;
import ch.obya.pta.booking.domain.event.ClientNews.Kind;
import ch.obya.pta.booking.infrastructure.data.SeedWriter;
import ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/** Personal trainings, as the business finds them in its agenda; with coaches of each scenario's own. */
@ScenarioScope
public class PersonalTrainingSteps {

    /** Where no other scenario books. */
    private static final LocalDate DAY = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(43);
    private static final String HOME = "Rue du Lac 3, 1003";

    @Inject
    World world;
    @Inject
    SeedWriter seeds;

    private final Map<String, String> coaches = new HashMap<>();

    // --- what is booked

    @Given("{person} has booked a personal training with Nina, at his home")
    public void has_booked(String person) {
        is_kept(person);
        pays(person).statusCode(200);
        world.listen();
    }

    @Given("a personal training with Nina is kept for {person}, who is paying for it")
    public void is_kept(String person) {
        // at night: she is free when the business's own coaches are not
        coach("Nina", List.of());
        world.speakOf(world.business().body(Map.of("article", World.PERSONAL_TRAINING, "format", "HOME", "address", "Rue du Lac 3", "postcode", "1003",
                        "start", DAY + "T02:00:00", "participant", World.id(person)))
                .post("/appointments/holds").then().statusCode(201).extract().<String>path("id"));
        assertThat(leader()).isEqualTo("Nina");
        world.listen();
    }

    @Given("a personal training with Nina was kept for {person}, who did not pay in time")
    public void was_kept(String person) {
        is_kept(person);
        seeds.holdUntil(Tenancy.FABIEN, world.session(), Instant.now().minusSeconds(60)).await().indefinitely();
    }

    @Given("Tom makes home visits there, and Marie does not")
    public void visits() {
        coach("Tom", List.of("1003"));
        coach("Marie", List.of("1200"));
    }

    // --- what the business does

    @When("Nina leaves")
    public void leaves() {
        world.business().post("/instructors/{id}/departure", coaches.get("Nina")).then().statusCode(200);
        assertThat(leader()).isNull();
    }

    @When("the business moves it to the next day, with another title, another place and more seats")
    public void moves_with_the_rest() {
        change(Map.of("title", "Bootcamp", "location", "City park", "maxSeats", 10), DAY.plusDays(1), "Nina");
    }

    @When("the business moves it to the next day and gives it to Tom")
    public void moves_and_gives() {
        coach("Tom", List.of());
        change(Map.of("title", "Personal training", "location", HOME), DAY.plusDays(1), "Tom");
    }

    @When("the business gives it to Tom")
    public void gives() {
        give(null);
        world.answer().then().statusCode(200);
    }

    @When("the business gives it to Tom, saying {string}")
    public void gives_saying(String word) {
        give(word);
    }

    @When("the business moves it")
    public void moves() {
        change(Map.of("title", "Personal training", "location", HOME), DAY.plusDays(1), "Nina");
    }

    @When("the business gives it another coach")
    public void gives_another() {
        give(null);
    }

    @When("the business cancels it at that moment")
    public void cancels() {
        world.answered(world.business().body(Map.of()).post("/sessions/{id}/cancellation", world.session()));
    }

    // --- what the business reads

    @Then("the business reads it in its agenda, booked by {person}")
    public void reads_it(String person) {
        agenda().body("find { it.id == '%s' }.client".formatted(world.session()), equalTo(World.id(person)))
                .body("find { it.id == '%s' }.heldUntil".formatted(world.session()), nullValue());
        world.business().queryParam("appointments", true).get("/sessions/{id}/details", world.session()).then().statusCode(200)
                .body("session.client", equalTo(World.id(person)), "session.location", equalTo(HOME));
    }

    @Then("{person} reads nothing of it")
    public void reads_nothing(String person) {
        assertThat(world.business().queryParams(Map.of("from", DAY.toString(), "to", DAY.toString(), "participant", World.id(person)))
                .get("/sessions").then().statusCode(200).extract().<List<String>>path("id")).doesNotContain(world.session());
        world.business().queryParam("participant", World.id(person)).get("/sessions/{id}/details", world.session()).then().statusCode(404);
        // who booked it is for the business alone
        world.business().queryParam("participant", World.id("Bob")).get("/sessions/{id}/details", world.session()).then().statusCode(200)
                .body("session.client", nullValue());
    }

    @Then("the business reads in its agenda until when it is kept for {person}")
    public void reads_until_when(String person) {
        agenda().body("find { it.id == '%s' }.heldUntil".formatted(world.session()), notNullValue())
                .body("find { it.id == '%s' }.client".formatted(world.session()), equalTo(World.id(person)));
    }

    @Then("the business no longer reads it in its agenda")
    public void no_longer_reads_it() {
        assertThat(agenda().extract().<List<String>>path("id")).doesNotContain(world.session());
    }

    @Then("it takes place the next day, with its title, at {person}'s home, for him alone")
    public void takes_place(String person) {
        world.answer().then().statusCode(200);
        world.business().get("/sessions/{id}", world.session()).then().statusCode(200)
                .body("day", equalTo(DAY.plusDays(1).toString()), "title", equalTo("Personal training"), "location", equalTo(HOME), "maxSeats", equalTo(1));
    }

    @Then("it is refused: it is being paid")
    public void is_refused() {
        world.answer().then().statusCode(409).body("code", equalTo("BeingPaid"));
    }

    @Then("{person} can still pay for it")
    public void can_pay(String person) {
        pays(person).statusCode(200).body("participantBooking", equalTo("DONE"), "day", equalTo(DAY.toString()));
    }

    @Then("Tom is proposed for it, and Marie is not")
    public void who_is_proposed() {
        assertThat(proposed()).contains("Tom").doesNotContain("Marie", "Nina");
    }

    @Then("nobody is proposed for it yet")
    public void nobody_yet() {
        assertThat(proposed()).isNull();
    }

    @Then("coaches are proposed for it")
    public void coaches_are_proposed() {
        assertThat(proposed()).isNotEmpty();
    }

    // --- what the client is told

    @Then("{person} is told that Tom leads it now")
    public void told_of_tom(String person) {
        world.answer().then().statusCode(200);
        assertThat(told(person, Kind.COACH).sessions()).singleElement().satisfies(s -> {
            assertThat(s.coach()).isEqualTo("Tom");
            assertThat(s.start()).isEqualTo(DAY.atTime(2, 0));
            assertThat(s.place()).isEqualTo(HOME);
            assertThat(s.before()).isNull();
        });
    }

    @Then("{person} is told once, of the day and of Tom")
    public void told_of_both(String person) {
        assertThat(told(person, Kind.MOVED).sessions()).singleElement().satisfies(s -> {
            assertThat(s.coach()).isEqualTo("Tom");
            assertThat(s.before().start()).isEqualTo(DAY.atTime(2, 0));
            assertThat(s.start()).isEqualTo(DAY.plusDays(1).atTime(2, 0));
        });
    }

    @Then("the word is refused, and Nina still leads it")
    public void word_is_refused() {
        world.answer().then().statusCode(400).body("code", equalTo("WordInvalid"));
        assertThat(leader()).isEqualTo("Nina");
    }

    /** The other scenarios count what is planned, and who is free. */
    @After("@appointments or @news")
    public void forget() {
        if (coaches.isEmpty()) return;
        world.business().queryParam("participant", World.id("Bob")).delete("/appointments/{id}/hold", world.session());
        world.business().delete("/sessions/{id}", world.session());
        coaches.values().forEach(id -> {
            world.business().post("/instructors/{id}/departure", id);
            world.business().delete("/instructors/{id}", id);
        });
    }

    private BookingEventMessage told(String person, Kind kind) {
        var news = world.announced("ClientNews");
        assertThat(news).singleElement().satisfies(n -> {
            assertThat(n.participant()).hasToString(World.id(person));
            assertThat(n.news()).isEqualTo(kind);
        });
        return news.getFirst();
    }

    private void coach(String name, List<String> areas) {
        var id = UUID.randomUUID().toString();
        coaches.put(name, id);
        world.business().body(Map.of("name", name)).put("/instructors/{id}", id).then().statusCode(201);
        world.business().body(Map.of("homeAreas", areas, "week", Arrays.stream(DayOfWeek.values()).map(d -> Map.of("day", d, "from", "02:00", "to", "04:00")).toList()))
                .put("/instructors/{id}/availability", id).then().statusCode(200);
    }

    private io.restassured.response.ValidatableResponse pays(String person) {
        return world.business().body(Map.of("participant", World.id(person), "payment", "order-of-" + person))
                .post("/appointments/{id}/confirm", world.session()).then();
    }

    private void give(String word) {
        if (!coaches.containsKey("Tom")) coach("Tom", List.of());
        world.listen();
        var given = new HashMap<String, Object>(Map.of("instructorId", coaches.get("Tom")));
        if (word != null) given.put("word", word);
        world.answered(world.business().body(given).put("/sessions/{id}/instructor", world.session()));
    }

    private void change(Map<String, Object> values, LocalDate day, String coach) {
        var changed = new HashMap<>(values);
        changed.putAll(Map.of("day", day.toString(), "start", "02:00", "stop", "03:00", "instructorId", coaches.get(coach)));
        world.listen();
        world.answered(world.business().body(changed).put("/sessions/{id}", world.session()));
    }

    private io.restassured.response.ValidatableResponse agenda() {
        return world.business().queryParams(Map.of("from", DAY.toString(), "to", DAY.toString(), "appointments", true)).get("/sessions").then().statusCode(200);
    }

    private List<String> proposed() {
        return world.business().queryParams(Map.of("from", DAY.toString(), "to", DAY.toString())).get("/sessions/proposals").then().statusCode(200)
                .extract().path("find { it.session == '%s' }?.candidates?.name".formatted(world.session()));
    }

    private String leader() {
        return world.business().queryParam("appointments", true).get("/sessions/{id}/details", world.session()).then().statusCode(200).extract().path("instructor?.name");
    }
}
