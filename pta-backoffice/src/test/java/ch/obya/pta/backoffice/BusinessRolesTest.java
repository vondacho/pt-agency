package ch.obya.pta.backoffice;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.ClaimType;
import io.quarkus.test.security.oidc.OidcSecurity;

import ch.obya.pta.common.tenant.edge.BusinessRoles;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/**
 * Staff of a business, as the platform's sign-in tells (its organization's groups): this back office serves
 * francois-marques in the tests, so only francois-marques' staff is staff here.
 */
@QuarkusTest
class BusinessRolesTest {

    @Test
    @TestSecurity(user = "dana", augmentors = BusinessRoles.class)
    @OidcSecurity(claims = @Claim(key = "organization", type = ClaimType.JSON_OBJECT,
            value = "{\"francois-marques\": {\"groups\": [\"/staff\"]}, \"luisa-castaneda\": {\"groups\": [\"/staff\"]}}"))
    void staff_of_this_business_is_staff_here() {
        given().when().get("/api/me").then().statusCode(200).body("staff", equalTo(true));
    }

    @Test
    @TestSecurity(user = "luisa", augmentors = BusinessRoles.class)
    @OidcSecurity(claims = @Claim(key = "organization", type = ClaimType.JSON_OBJECT,
            value = "{\"luisa-castaneda\": {\"groups\": [\"/staff\", \"/coach\"]}}"))
    void staff_of_another_business_is_nobody_here() {
        given().when().get("/api/me").then().statusCode(200).body("staff", equalTo(false));
        given().when().get("/api/articles").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "marco", roles = "staff", augmentors = BusinessRoles.class)
    @OidcSecurity(claims = @Claim(key = "organization", type = ClaimType.JSON_OBJECT,
            value = "{\"francois-marques\": {\"groups\": [\"/coach\"]}}"))
    void staff_granted_outside_the_business_counts_for_nothing() {
        // e.g. a realm role of the realm before the platform
        given().when().get("/api/me").then().statusCode(200).body("staff", equalTo(false));
    }

    @Test
    @TestSecurity(user = "francois", augmentors = BusinessRoles.class)
    @OidcSecurity(claims = @Claim(key = "organization", type = ClaimType.JSON_OBJECT,
            value = "{\"francois-marques\": {\"groups\": [\"/owner\"]}}"))
    void the_owner_runs_the_business_its_back_office_too() {
        given().when().get("/api/me").then().statusCode(200).body("staff", equalTo(true), "owner", equalTo(true));
    }
}
