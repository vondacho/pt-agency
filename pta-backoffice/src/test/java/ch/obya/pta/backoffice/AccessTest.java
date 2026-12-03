package ch.obya.pta.backoffice;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/** Who may use the back office: signed-in staff only; the SPA's own state-changing calls only. */
@QuarkusTest
class AccessTest {

    @Test
    void anonymous_visitors_must_sign_in() {
        given().when().get("/api/me").then().statusCode(401);
        given().when().get("/api/articles").then().statusCode(401);
    }

    @Test
    @TestSecurity(user = "alice")
    void signed_in_users_who_are_not_staff_are_told_so_and_refused() {
        given().when().get("/api/me").then().statusCode(200).body("staff", equalTo(false));
        given().when().get("/api/articles").then().statusCode(403);
        given().when().get("/api/customers").then().statusCode(403);
        given().when().get("/api/sessions").then().statusCode(403);
        given().when().get("/api/subscription-requests").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void staff_is_staff() {
        given().when().get("/api/me").then().statusCode(200).body("staff", equalTo(true), "name", equalTo("dana"),
                // a back office serving one business (pta.tenant): its slug for a name
                "business.id", equalTo("francois-marques"), "business.name", equalTo("francois-marques"));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void state_changing_calls_need_the_spa_header() {
        given().contentType("application/json").body("{}").when().post("/api/articles")
                .then().statusCode(403).body("detail", equalTo("Missing X-PTA-Request header."));
    }
}
