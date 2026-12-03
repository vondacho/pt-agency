package ch.obya.pta.customer.infrastructure.web;

import static ch.obya.pta.customer.Tenancy.FRANCOIS;
import static ch.obya.pta.customer.Tenancy.LUISA;
import static ch.obya.pta.customer.Tenancy.as;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/** François and Luisa share pta-customer: neither sees nor changes the other's participants and their passes. */
@TestHTTPEndpoint(CustomerResource.class)
@QuarkusTest
class TenantIsolationTest {

    static final String ALICE = "20000000-0000-0000-0000-00000000000a";
    static final String CAMILLE = "21000000-0000-0000-0000-000000000001";
    static final String CAMILLE_CARD = "31000000-0000-0000-0000-000000000001";

    @Test
    void each_business_lists_its_own_participants() {
        as(LUISA).when().get().then().statusCode(200)
                .body("id.id", hasItems(CAMILLE, "21000000-0000-0000-0000-000000000002"), "id.id", not(hasItem(ALICE)));
        as(FRANCOIS).when().get().then().statusCode(200)
                .body("id.id", hasItem(ALICE), "id.id", not(hasItem(CAMILLE)));
    }

    @Test
    void another_business_participant_is_unknown_even_by_its_id() {
        as(LUISA).when().get("/{id}", ALICE).then().statusCode(404);
        as(LUISA).queryParam("at", LocalDate.now().toString()).when().get("/{id}/subscriptions", ALICE).then().statusCode(404);
        as(FRANCOIS).when().get("/{id}", CAMILLE).then().statusCode(404);
    }

    @Test
    void another_business_participant_buys_nothing() {
        as(LUISA).contentType("application/json").body("{\"articleId\":\"51000000-0000-0000-0000-000000000001\"}")
                .when().put("/{id}/purchases/{payment}", ALICE, UUID.randomUUID().toString())
                .then().statusCode(404);
    }

    @Test
    void a_pass_is_used_in_its_business_only() {
        var session = UUID.randomUUID().toString();
        as(FRANCOIS).when().put("/{id}/subscriptions/{subscription}/charges/{session}", CAMILLE, CAMILLE_CARD, session)
                .then().statusCode(404);
        as(LUISA).queryParam("at", LocalDate.now().toString()).when().get("/{id}/subscriptions", CAMILLE)
                .then().statusCode(200).body("find { it.id.id == '%s' }.credits".formatted(CAMILLE_CARD), org.hamcrest.Matchers.equalTo(10));
    }

    @Test
    void a_call_without_business_is_refused() {
        given().when().get().then().statusCode(400);
    }
}
