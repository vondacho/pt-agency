package ch.obya.pta.acceptance;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import jakarta.inject.Inject;

import org.eclipse.microprofile.config.ConfigProvider;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;

import ch.obya.pta.booking.infrastructure.messaging.Interruption;
import ch.obya.pta.booking.infrastructure.messaging.OutboxRelay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** pta-booking stops halfway, and two people change a class at once. */
public class InterruptionSteps {

    @Inject
    World world;

    @Inject
    Interruption interruption;

    @Inject
    OutboxRelay relay;

    @Inject
    PlanningSteps planning;

    @Given("the service stops as soon as it has cancelled a session")
    @Given("the service stops as soon as it has booked a session")
    public void stops() {
        interruption.stop();
    }

    @When("the service is back")
    public void is_back() {
        interruption.back();
        relay.flush().await().indefinitely();
        // it goes on looking for what is left: nothing is, the second time
        relay.flush().await().indefinitely();
    }

    @After
    public void never_stopped_for_the_next_one() {
        interruption.back();
    }

    @Given("{person} holds a pass")
    public void holds_a_pass(String person) {
        assertThat(World.PASSES).containsKey(person);
    }

    @Then("{person} gets her session back on her pass, once")
    public void given_back_once(String person) {
        planning.gets_the_session_back(person);
    }

    @Then("the class is taken from her pass, once")
    public void taken_once() {
        assertThat(world.announced("SubscriptionCharged", "Alice")).singleElement().satisfies(charge -> {
            assertThat(charge.session()).hasToString(world.session());
            assertThat(charge.subscription()).hasToString(World.PASSES.get("Alice"));
        });
    }

    @Given("Monday's class is being changed by someone else")
    public void is_planned() {
        world.plan(List.of(LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY))), "18:00", "19:00", 10);
    }

    /** The other one's change is written, not finished yet, when Alice's booking reads the class; then it is. */
    @When("{person} books it at that moment and is refused")
    public void books_meanwhile(String person) throws Exception {
        world.listen();
        var session = world.session();
        try (var other = database(); var watch = database()) {
            other.setAutoCommit(false);
            try (var change = other.prepareStatement("update booking.session set version = version + 1 where id = ?")) {
                change.setString(1, session);
                assertThat(change.executeUpdate()).isEqualTo(1);
            }
            var booking = CompletableFuture.<Response>supplyAsync(() -> world.book(person, session));
            waitsForTheOther(watch);
            other.commit();
            booking.get().then().statusCode(409).body("code", equalTo("ConcurrentModification"));
        }
    }

    @Then("nothing is taken from her pass")
    public void nothing_taken() {
        relay.flush().await().indefinitely();
        assertThat(world.announced("SubscriptionCharged", "Alice")).isEmpty();
        assertThat(world.announced("SessionBooked", "Alice")).isEmpty();
    }

    private static void waitsForTheOther(Connection watch) throws SQLException, InterruptedException {
        for (int i = 0; i < 200; i++) {
            try (var waiting = watch.createStatement().executeQuery("select count(*) from pg_locks where not granted")) {
                waiting.next();
                if (waiting.getInt(1) > 0) return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("the booking never came to be saved");
    }

    private static Connection database() throws SQLException {
        var config = ConfigProvider.getConfig();
        return DriverManager.getConnection(config.getValue("quarkus.datasource.jdbc.url", String.class),
                config.getValue("quarkus.datasource.username", String.class), config.getValue("quarkus.datasource.password", String.class));
    }
}
