package ch.obya.pta.acceptance;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import io.quarkus.test.common.DevServicesContext;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.caller.CallerKeys;
import ch.obya.pta.common.tenant.TenantContext;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * pta-invoicing as it is deployed, for the integration tests (*IT): the packaged application, or its native executable with
 * {@code -Dnative}, reached over HTTP only. It has the settings of production, so its callers prove who they are.
 */
public class AsDeployed implements QuarkusTestProfile {

    private static final String MAIN_KEY = "for-the-tests-only-0123456789abcdef";

    /** What Stripe signs its notifications with. */
    static final String WEBHOOK_SECRET = "whsec_test_dummy";

    @Override
    public Map<String, String> getConfigOverrides() {
        // any free port for the health checks: they run beside a platform already started
        return Map.of("pta.callers.key", MAIN_KEY, "quarkus.management.port", "0",
                "pta.stripe.secret-key", "sk_test_dummy", "pta.stripe.webhook-secret", WEBHOOK_SECRET,
                "pta.payment.own-account-business", "fabien-gerard");
    }

    static RequestSpecification calledBy(String caller) {
        return given().header(CallerKeys.CALLER, caller).header(CallerKeys.KEY, new CallerKeys(MAIN_KEY).of(caller));
    }

    static RequestSpecification calledBy(String caller, String business) {
        return calledBy(caller).header(TenantContext.HEADER, business);
    }

    /** What the service does by itself a little later: true within a minute and a half. */
    static void soon(Runnable assertion) {
        var until = Instant.now().plus(Duration.ofSeconds(90));
        while (true) {
            try {
                assertion.run();
                return;
            } catch (AssertionError e) {
                if (Instant.now().isAfter(until)) throw e;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /**
     * Each kind of thing the service keeps was written, since a class missing from the native executable shows only then:
     * a table nothing was ever written to is one these tests forgot.
     */
    static void everyTableWasWritten(DevServicesContext services) {
        // PostgreSQL's own count of the rows added, those removed since too; it lags by some seconds
        var until = Instant.now().plus(Duration.ofSeconds(30));
        List<String> empty;
        do {
            empty = neverWritten(services.devServicesProperties());
        } while (!empty.isEmpty() && Instant.now().isBefore(until));
        assertThat(empty).as("tables nothing was written to").isEmpty();
    }

    private static List<String> neverWritten(Map<String, String> database) {
        try (var connection = DriverManager.getConnection(database.get("quarkus.datasource.jdbc.url"),
                database.get("quarkus.datasource.username"), database.get("quarkus.datasource.password"));
                var tables = connection.createStatement().executeQuery("""
                        select relname from pg_stat_user_tables, pg_sleep(0.5)
                        where n_tup_ins = 0 and relname not like 'databasechangelog%' order by relname""")) {
            var names = new ArrayList<String>();
            while (tables.next()) names.add(tables.getString(1));
            return names;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
