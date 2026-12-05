package ch.obya.pta.booking.infrastructure.web;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
import static ch.obya.pta.booking.Tenancy.as;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

import ch.obya.pta.booking.infrastructure.data.DevSeed;

/** A coach's account names their instructor in each business they work for, and their sessions there. */
@QuarkusTest
class CoachAgendaTest {

    static final String LEA_AT_FRANCOIS = "60000000-0000-0000-0000-000000000001";
    static final String LEA_AT_LUISA = "61000000-0000-0000-0000-000000000002";

    @Test
    void a_coach_account_is_an_instructor_in_each_business_they_work_for() {
        as(FRANCOIS).queryParam("account", DevSeed.LEA_ACCOUNT).when().get("/instructors").then().statusCode(200)
                .body("id", contains(LEA_AT_FRANCOIS));
        as(LUISA).queryParam("account", DevSeed.LEA_ACCOUNT).when().get("/instructors").then().statusCode(200)
                .body("id", contains(LEA_AT_LUISA));
        // Marco works for François only
        as(LUISA).queryParam("account", DevSeed.MARCO_ACCOUNT).when().get("/instructors").then().statusCode(200)
                .body("$", empty());
    }

    @Test
    void the_sessions_of_one_instructor() {
        var from = LocalDate.now().minusDays(7).toString();
        var to = LocalDate.now().plusDays(14).toString();
        as(LUISA).queryParam("from", from).queryParam("to", to).queryParam("instructor", LEA_AT_LUISA)
                .queryParam("appointments", true)
                .when().get("/sessions").then().statusCode(200)
                .body("$", not(empty()), "title", everyItem(equalTo("Zumba Gold")), "instructor", everyItem(equalTo("Léa Dubois")));
        // her appointments at François' included, nobody else's
        as(FRANCOIS).queryParam("from", from).queryParam("to", to).queryParam("instructor", LEA_AT_FRANCOIS)
                .queryParam("appointments", true)
                .when().get("/sessions").then().statusCode(200)
                .body("instructor", everyItem(equalTo("Léa Dubois")));
        // an instructor of another business leads nothing here
        as(FRANCOIS).queryParam("from", from).queryParam("to", to).queryParam("instructor", LEA_AT_LUISA)
                .when().get("/sessions").then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    void where_a_coach_coaches_across_businesses() {
        // the platform's query: no business named
        io.restassured.RestAssured.given().queryParam("account", DevSeed.LEA_ACCOUNT).when().get("/platform/instructors")
                .then().statusCode(200)
                .body("business", org.hamcrest.Matchers.contains("francois-marques", "luisa-castaneda"),
                        "id", org.hamcrest.Matchers.contains("60000000-0000-0000-0000-000000000001", "61000000-0000-0000-0000-000000000002"));
        io.restassured.RestAssured.given().queryParam("account", "nobody").when().get("/platform/instructors")
                .then().statusCode(200).body("size()", org.hamcrest.Matchers.equalTo(0));
        io.restassured.RestAssured.given().when().get("/platform/instructors").then().statusCode(400);
    }
}
