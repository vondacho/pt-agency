package ch.obya.pta.acceptance;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;

/** What pta-invoicing does for its users, as src/test/resources/features tells it, through its API. */
@QuarkusTestResource(value = MicrocksResource.class, restrictToAnnotatedClass = true)
@CucumberOptions(features = "classpath:features", glue = "ch.obya.pta.acceptance",
        plugin = {"html:target/cucumber/pta-invoicing.html", "message:target/cucumber/pta-invoicing.ndjson"})
class AcceptanceTest extends CucumberQuarkusTest {
}
