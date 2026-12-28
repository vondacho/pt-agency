package ch.obya.pta.acceptance;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;

/** What pta-shopping does for its users, as src/test/resources/features tells it, through its API. */
@CucumberOptions(features = "classpath:features", glue = "ch.obya.pta.acceptance",
        plugin = {"html:target/cucumber/pta-shopping.html", "message:target/cucumber/pta-shopping.ndjson"})
class AcceptanceTest extends CucumberQuarkusTest {
}
