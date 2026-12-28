package ch.obya.pta.acceptance;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;

/** The domain's first scenarios, on the objects themselves; those through the API are run by AcceptanceTest. */
@CucumberOptions(features = "classpath:book-session.feature", glue = "ch.obya.pta.acceptance")
class BookingATest extends CucumberQuarkusTest {}
