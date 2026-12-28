package ch.obya.pta.acceptance;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.common.QuarkusTestResource;

/** What pta-customer does for its users, as src/test/resources/features tells it, through its API. */
@QuarkusTestResource(value = MicrocksResource.class, restrictToAnnotatedClass = true)
@CucumberOptions(features = "classpath:features", glue = "ch.obya.pta.acceptance",
        plugin = {"html:target/cucumber/pta-customer.html", "message:target/cucumber/pta-customer.ndjson"})
class AcceptanceTest extends CucumberQuarkusTest {
}
