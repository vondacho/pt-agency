package ch.obya.pta.acceptance;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import ch.obya.pta.booking.domain.event.ClientNews.Kind;
import ch.obya.pta.booking.domain.event.ClientNews.Moment;
import ch.obya.pta.booking.domain.event.ClientNews.Paid;
import ch.obya.pta.booking.domain.event.ClientNews.Status;
import ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage;
import ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage.Told;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** What clients are to be told of their sessions, as pta-customer hears it. */
public class NewsSteps {

    private static final LocalDate MONDAY = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));
    private static final String STUDIO = "a0000000-0000-0000-0000-0000000000a1";
    private static final String PARK = "a0000000-0000-0000-0000-0000000000a2";

    @Inject
    World world;

    /** the class as last planned, to change one of its values */
    private Map<String, Object> planned = Map.of();
    /** where and when it was, then is */
    private Moment was;
    private Moment is;

    // --- what is planned

    @Given("{person} has booked Monday's class at the studio, in room 1")
    public void has_booked_at_the_studio(String person) {
        venue(STUDIO, "Studio Lac", "Rue du Lac 12, 1003 Lausanne");
        venue(PARK, "Parc de Milan", "Avenue de Milan, 1007 Lausanne");
        planned = new HashMap<>(Map.of("title", "Bootcamp", "day", MONDAY.toString(), "start", "18:00", "stop", "19:00", "location", "room 1",
                "venueId", STUDIO, "maxSeats", 10));
        world.plan(planned);
        booked(person, "DONE");
        was = new Moment(MONDAY.atTime(18, 0), MONDAY.atTime(19, 0), "Studio Lac, room 1", "Rue du Lac 12, 1003 Lausanne");
        world.listen();
    }

    @Given("Monday's class takes place from two participants, and {person} is pre-booked")
    public void waits_for_enough_people(String person) {
        world.plan(Map.of("day", MONDAY.toString(), "start", "18:00", "stop", "19:00", "location", "City park", "minSeats", 2, "maxSeats", 10));
        booked(person, "PREBOOKED");
        world.listen();
    }

    // --- what the business does

    @When("the business cancels Monday's class, saying {string}")
    public void cancels(String word) {
        world.listen();
        world.business().body(Map.of("word", word)).post("/sessions/{id}/cancellation", world.session()).then().statusCode(204);
    }

    @When("^the business cancels Monday's class with a word (holding a link|that is too long)$")
    public void cancels_with_a_wrong_word(String wrong) {
        world.listen();
        var word = wrong.equals("holding a link") ? "All on www.example.com" : "é".repeat(301);
        world.answered(world.business().body(Map.of("word", word)).post("/sessions/{id}/cancellation", world.session()));
    }

    @Then("the word is refused, and the class is still planned")
    public void is_refused() {
        world.answer().then().statusCode(400).body("code", equalTo("WordInvalid"));
        world.business().get("/sessions/{id}", world.session()).then().statusCode(200);
    }

    @When("^the business changes its (day|time|venue|room), saying \"([^\"]*)\"$")
    public void moves(String what, String word) {
        var tuesday = MONDAY.plusDays(1);
        is = switch (what) {
            case "day" -> new Moment(tuesday.atTime(18, 0), tuesday.atTime(19, 0), was.place(), was.address());
            case "time" -> new Moment(MONDAY.atTime(20, 0), MONDAY.atTime(21, 0), was.place(), was.address());
            case "venue" -> new Moment(was.start(), was.stop(), "Parc de Milan", "Avenue de Milan, 1007 Lausanne");
            default -> new Moment(was.start(), was.stop(), "Studio Lac, room 2", was.address());
        };
        change(switch (what) {
            case "day" -> Map.of("day", tuesday.toString());
            case "time" -> Map.of("start", "20:00", "stop", "21:00");
            // no room there: at the venue
            case "venue" -> Map.of("venueId", PARK, "location", "");
            default -> Map.of("location", "room 2");
        }, word);
    }

    @When("the business changes its title, its note, its coach and its number of seats")
    public void changes_the_rest() {
        var coach = UUID.randomUUID().toString();
        world.business().body(Map.of("name", "Tom")).put("/instructors/{id}", coach).then().statusCode(201);
        change(Map.of("title", "Bootcamp, all levels", "note", "Bring water", "instructorId", coach, "maxSeats", 12), null);
    }

    @When("the business moves the second one and those after to 20:00")
    public void moves_the_rest() {
        world.listen();
        world.business().queryParam("following", true)
                .body(Map.of("title", "Bootcamp", "day", MONDAY.plusWeeks(1).toString(), "start", "20:00", "stop", "21:00", "location", "City park", "maxSeats", 10))
                .put("/sessions/{id}", world.sessions().get(1)).then().statusCode(200);
    }

    @When("the business adds a seat to it")
    public void adds_a_seat() {
        world.listen();
        world.business().body(Map.of("title", "Bootcamp", "day", MONDAY.toString(), "start", "18:00", "stop", "19:00", "location", "City park", "maxSeats", 2))
                .put("/sessions/{id}", world.session()).then().statusCode(200);
    }

    @When("the business makes it a class of ten seats, which takes place from three participants")
    public void needs_more_people() {
        world.listen();
        world.business().body(Map.of("title", "Bootcamp", "day", MONDAY.toString(), "start", "18:00", "stop", "19:00", "location", "City park",
                "minSeats", 3, "maxSeats", 10)).put("/sessions/{id}", world.session()).then().statusCode(200);
    }

    // --- what the clients do

    @When("{person} cancels her booking")
    public void gives_up(String person) {
        world.listen();
        world.business().delete("/sessions/{id}/bookings/{person}", world.session(), World.id(person)).then().statusCode(204);
    }

    @When("{person} books it")
    public void books(String person) {
        world.listen();
        booked(person, "DONE");
    }

    // --- who is told what

    @Then("{person} is told that it is cancelled and that her session is back on her pass")
    public void cancelled_back_on_the_pass(String person) {
        assertThat(told(person, Kind.CANCELLED)).satisfies(s -> {
            assertThat(s.id()).hasToString(world.session());
            assertThat(s.title()).isEqualTo("Bootcamp");
            assertThat(s.start()).isEqualTo(MONDAY.atTime(18, 0));
            assertThat(s.stop()).isEqualTo(MONDAY.atTime(19, 0));
            assertThat(s.place()).isEqualTo("City park");
            assertThat(s.status()).isEqualTo(Status.BOOKED);
            assertThat(s.paid()).isEqualTo(Paid.PASS);
            assertThat(s.subscription()).hasToString(World.PASSES.get(person));
        });
    }

    @Then("{person} is told that it is cancelled, and that nothing was charged")
    public void cancelled_nothing_charged(String person) {
        assertThat(told(person, Kind.CANCELLED)).satisfies(s -> {
            assertThat(s.status()).isEqualTo(Status.WAITING);
            assertThat(s.paid()).isEqualTo(Paid.NOTHING);
            assertThat(s.subscription()).isNull();
        });
    }

    @Then("{person} is told that it is cancelled and that his payment is being refunded")
    public void cancelled_refunded(String person) {
        assertThat(told(person, Kind.CANCELLED).paid()).isEqualTo(Paid.ONLINE);
    }

    @Then("both read {string}")
    public void both_read(String word) {
        assertThat(world.announced("ClientNews")).hasSize(2).extracting(BookingEventMessage::word).containsOnly(word);
    }

    @Then("she reads {string}")
    @Then("he reads {string}")
    public void reads(String word) {
        assertThat(world.announced("ClientNews")).extracting(BookingEventMessage::word).containsExactly(word);
    }

    @Then("{person} is told once, of both classes")
    public void told_of_both(String person) {
        both(person, Kind.CANCELLED);
    }

    @Then("{person} is told once, of both classes moved")
    public void told_of_both_moved(String person) {
        assertThat(both(person, Kind.MOVED).sessions()).allSatisfy(s -> {
            assertThat(s.before().start().toLocalTime()).isEqualTo(LocalTime.of(18, 0));
            assertThat(s.start().toLocalTime()).isEqualTo(LocalTime.of(20, 0));
            assertThat(s.before().start().toLocalDate()).isEqualTo(s.start().toLocalDate());
        });
    }

    private BookingEventMessage both(String person, Kind kind) {
        var news = world.announced("ClientNews");
        assertThat(news).singleElement().satisfies(n -> {
            assertThat(n.participant()).hasToString(World.id(person));
            assertThat(n.news()).isEqualTo(kind);
            assertThat(n.sessions()).extracting(s -> s.id().toString()).containsExactlyElementsOf(world.sessions().subList(1, 3));
        });
        return news.getFirst();
    }

    @Then("nobody is told")
    public void nobody() {
        assertThat(world.announced("ClientNews")).isEmpty();
    }

    @Then("{person} is told what it was and what it is now")
    public void told_before_and_now(String person) {
        assertThat(told(person, Kind.MOVED)).satisfies(s -> {
            assertThat(s.before()).isEqualTo(was);
            assertThat(new Moment(s.start(), s.stop(), s.place(), s.address())).isEqualTo(is);
            assertThat(s.status()).isEqualTo(Status.BOOKED);
            assertThat(s.paid()).isNull();
        });
    }

    @Then("{person} is told that she has a seat")
    public void has_a_seat(String person) {
        assertThat(told(person, Kind.SEATED).status()).isEqualTo(Status.BOOKED);
    }

    @Then("{person} is told that she has a seat, and that the class is still to be confirmed")
    public void has_a_seat_to_be_confirmed(String person) {
        assertThat(told(person, Kind.SEATED).status()).isEqualTo(Status.PREBOOKED);
    }

    @Then("{person} is told that it takes place")
    public void takes_place(String person) {
        assertThat(told(person, Kind.CONFIRMED).status()).isEqualTo(Status.BOOKED);
    }

    @Then("{person} is not told: she did it herself")
    @Then("{person} is not told: nothing changed for her")
    @Then("{person} is not told: she reads it on her screen")
    public void not_told(String person) {
        assertThat(world.announced("ClientNews", person)).isEmpty();
    }

    /** The one session of the one message to them. */
    private Told told(String person, Kind kind) {
        var news = world.announced("ClientNews", person);
        assertThat(news).singleElement().satisfies(n -> {
            assertThat(n.news()).isEqualTo(kind);
            assertThat(n.tenant()).isEqualTo("fabien-gerard");
            assertThat(n.sessions()).hasSize(1);
        });
        return news.getFirst().sessions().getFirst();
    }

    private void change(Map<String, Object> values, String word) {
        world.listen();
        var changed = new HashMap<>(planned);
        changed.putAll(values);
        if (word != null) changed.put("word", word);
        world.business().body(changed).put("/sessions/{id}", world.session()).then().statusCode(200);
    }

    private void venue(String id, String name, String address) {
        assertThat(world.business().body(Map.of("name", name, "address", address)).put("/venues/{id}", id).statusCode()).isIn(200, 201);
    }

    private void booked(String person, String status) {
        world.book(person, world.session()).then().statusCode(201).body("status", equalTo(status));
    }
}
