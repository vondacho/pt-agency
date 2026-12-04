package ch.obya.pta.www.auth;

import java.util.Map;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/** Before the platform, a site's accounts were linked by customer_id: only the legacy business still reads it. */
@QuarkusTest
@TestProfile(LegacyLinkTest.NoLegacy.class)
class LegacyLinkTest {

    public static class NoLegacy implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("pta.tenant.legacy", "");
        }
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customer_id", value = "20000000-0000-0000-0000-00000000000a"))
    void customer_id_counts_for_nothing_but_in_the_legacy_business() {
        given().when().get("/api/me").then().statusCode(200).body("linked", equalTo(false));
    }
}
