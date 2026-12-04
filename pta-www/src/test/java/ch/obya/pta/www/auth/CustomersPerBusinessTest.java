package ch.obya.pta.www.auth;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.ClaimType;
import io.quarkus.test.security.oidc.OidcSecurity;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/**
 * One account, a participant of each business on its own: the site of a business (francois-marques in the tests)
 * knows only its own participant from the {@code customers} claim.
 */
@QuarkusTest
class CustomersPerBusinessTest {

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customers", type = ClaimType.JSON_ARRAY,
            value = "[\"luisa-castaneda/31000000-0000-0000-0000-000000000001\", \"francois-marques/20000000-0000-0000-0000-00000000000a\"]"))
    void the_participant_of_this_business() {
        given().when().get("/api/me").then().statusCode(200).body("linked", equalTo(true));
    }

    @Test
    @TestSecurity(user = "alice")
    @OidcSecurity(claims = @Claim(key = "customers", type = ClaimType.JSON_ARRAY,
            value = "[\"luisa-castaneda/31000000-0000-0000-0000-000000000001\"]"))
    void a_participant_of_another_business_only_is_not_one_here() {
        given().when().get("/api/me").then().statusCode(200).body("linked", equalTo(false));
    }
}
