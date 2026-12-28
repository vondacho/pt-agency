package ch.obya.pta.acceptance;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;

/** What pta-tenant does for its users, as src/test/resources/features tells it, through its API. */
@CucumberOptions(features = "classpath:features", glue = "ch.obya.pta.acceptance",
        plugin = {"html:target/cucumber/pta-tenant.html", "message:target/cucumber/pta-tenant.ndjson"})
class AcceptanceTest extends CucumberQuarkusTest {
}
