package ch.obya.pta.acceptance;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;

/** What pta-training does for its users, as src/test/resources/features tells it, through its API. */
@CucumberOptions(features = "classpath:features", glue = "ch.obya.pta.acceptance",
        plugin = {"html:target/cucumber/pta-training.html", "message:target/cucumber/pta-training.ndjson"})
class AcceptanceTest extends CucumberQuarkusTest {
}
