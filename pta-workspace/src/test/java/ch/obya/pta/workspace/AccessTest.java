package ch.obya.pta.workspace;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/** Who may use the coach workspace: signed-in coaches only. */
@QuarkusTest
class AccessTest {

    @Test
    void anonymous_visitors_must_sign_in() {
        given().when().get("/api/me").then().statusCode(401);
        given().when().get("/api/agenda").then().statusCode(401);
    }

    @Test
    @TestSecurity(user = "alice")
    void signed_in_users_who_are_not_coaches_are_told_so_and_refused() {
        given().when().get("/api/me").then().statusCode(200)
                .body("coach", equalTo(false), "instructor", nullValue(), "business.id", equalTo("luisa-castaneda"),
                        // a business unknown to pta-tenant in the tests: the workspace's own languages
                        "languages", org.hamcrest.Matchers.contains("fr", "en", "de", "es", "pt"),
                        "defaultLanguage", equalTo("en"));
        given().when().get("/api/agenda").then().statusCode(403);
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void staff_is_not_a_coach() {
        given().when().get("/api/agenda").then().statusCode(403);
    }
}
