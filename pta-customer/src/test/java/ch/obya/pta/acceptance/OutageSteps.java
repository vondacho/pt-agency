package ch.obya.pta.acceptance;

import java.time.Duration;

import jakarta.inject.Inject;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.vertx.core.json.JsonObject;
import io.vertx.mutiny.sqlclient.Pool;

import static org.assertj.core.api.Assertions.assertThat;

/** The clients' records cannot be read for a while: JetStream, whose time is counted here, gives the message again. */
@ScenarioScope
public class OutageSteps {

    @Inject
    World world;

    @Inject
    PassSteps passes;

    @Inject
    Pool pool;

    private JsonObject cancellation;
    private int given;
    private boolean out;

    @Given("Alice cancelled a class booked with her pass")
    public void cancelled() {
        passes.has_a_pass("Alice");
        passes.is_booked();
        passes.has_left(9);
        cancellation = world.cancelled();
    }

    @Given("her pass could not be read for three hours")
    public void cannot_be_read() {
        rename("customer", "customer_out_of_order");
        out = true;
        for (var since = Duration.ZERO; since.compareTo(Duration.ofHours(3)) < 0; ) {
            var wait = given();
            assertThat(wait).as("asked to be given again").isPositive();
            since = since.plus(wait);
        }
    }

    @When("it can be read again")
    public void can_be_read() {
        back();
        assertThat(given()).as("dealt with").isNull();
    }

    @Then("the session is back on her pass")
    public void is_back() {
        passes.has_left(10);
    }

    @After
    public void back() {
        if (out) rename("customer_out_of_order", "customer");
        out = false;
    }

    private Duration given() {
        given++;
        assertThat(given).as("times JetStream gives the message").isLessThanOrEqualTo(World.deliveries());
        return world.give(cancellation, given);
    }

    private void rename(String table, String name) {
        pool.query("alter table customer." + table + " rename to " + name).execute().await().indefinitely();
    }
}
