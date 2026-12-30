package ch.obya.pta.callers;

import java.util.Map;

import io.quarkiverse.cucumber.CucumberOptions;
import io.quarkiverse.cucumber.CucumberQuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

/** Who pta-invoicing answers, once it asks its callers who they are, as in production; the other scenarios speak of what it does. */
@TestProfile(KnownCallersTest.Asking.class)
@CucumberOptions(features = "classpath:callers", glue = "ch.obya.pta.callers",
        plugin = {"html:target/cucumber/pta-invoicing-callers.html", "message:target/cucumber/pta-invoicing-callers.ndjson"})
class KnownCallersTest extends CucumberQuarkusTest {

    static final String MAIN_KEY = "for-the-tests-only-0123456789abcdef";

    public static class Asking implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("pta.callers.mode", "refuse", "pta.callers.key", MAIN_KEY);
        }
    }
}
