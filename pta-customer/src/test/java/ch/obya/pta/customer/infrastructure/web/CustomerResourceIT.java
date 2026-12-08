package ch.obya.pta.customer.infrastructure.web;

import ch.obya.pta.customer.domain.vo.CustomerId;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.*;

import java.util.Map;

import static ch.obya.pta.customer.domain.util.Samples.johnDoe;
import static ch.obya.pta.customer.domain.util.Samples.sherlockHolmes;
import static ch.obya.pta.customer.Tenancy.FRANCOIS;
import static ch.obya.pta.customer.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;


@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
/**
 * The customer API of the packaged application (a black box over HTTP), against the storage from Dev Services: the
 * jar starts, applies its Liquibase changelog and serves the whole lifecycle of a customer.
 */
@TestHTTPEndpoint(CustomerResource.class)
@QuarkusIntegrationTest
class CustomerResourceIT {

    final CustomerDto johnDoe = CustomerDto.from(johnDoe()).toBuilder().id(null).build();
    final CustomerDto sherlockHolmes = CustomerDto.from(sherlockHolmes()).toBuilder().id(null).build();

    static CustomerId id;

    @Order(1)
    @Test
    void should_create_customer() {
        assertThat(id = as(FRANCOIS)
                .contentType(ContentType.JSON)
                .body(johnDoe)
                .when()
                .post()
                .then()
                .log().all()
                .statusCode(201)
                .extract().jsonPath().getObject("", CustomerId.class)).isNotNull();
        assertThat(id.id()).isNotNull();
    }

    @Order(2)
    @Test
    void should_get_customer() {
        assertThat(id).isNotNull();
        assertThat(
                as(FRANCOIS)
                        .when()
                        .get("/{id}", Map.of("id", id.id()))
                        .then()
                        .log().all()
                        .statusCode(200)
                        .extract().jsonPath().getObject("", CustomerDto.class))
                .extracting(CustomerDto::firstName, CustomerDto::lastName)
                .containsExactly(johnDoe.firstName(), johnDoe.lastName());
    }

    @Order(3)
    @Test
    void should_list_customers() {
        assertThat(
                as(FRANCOIS)
                        .when()
                        .get()
                        .then()
                        .log().all()
                        .statusCode(200)
                        .extract().jsonPath().getList("", CustomerDto.class))
                .extracting(CustomerDto::firstName, CustomerDto::lastName)
                .contains(tuple(johnDoe.firstName(), johnDoe.lastName()));
    }

    @Order(4)
    @Test
    void should_search_customers() {
        assertThat(
                as(FRANCOIS)
                    .when()
                    .queryParams("firstName", "ne:jude")
                    .queryParams("lastName", "eq:Doe")
                    .queryParams("birth", "eq:1966-04-05")
                    .queryParams("gender", "eq:MALE")
                    .get()
                    .then()
                    .log().all()
                    .statusCode(200)
                    .extract().jsonPath().getList("", CustomerDto.class))
                .extracting(CustomerDto::firstName, CustomerDto::lastName)
                .contains(tuple(johnDoe.firstName(), johnDoe.lastName()));
    }

    @Order(5)
    @Test
    void should_replace_customer() {
        as(FRANCOIS)
                .contentType(ContentType.JSON)
                .body(sherlockHolmes)
                .when()
                .put("/{id}", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(204);

        //get
        assertThat(
                as(FRANCOIS)
                    .when()
                    .get("/{id}", Map.of("id", id.id()))
                    .then()
                    .log().all()
                    .statusCode(200)
                    .extract().jsonPath().getObject("", CustomerDto.class))
                .extracting(
                        CustomerDto::firstName,
                        CustomerDto::lastName,
                        CustomerDto::birth,
                        CustomerDto::delivery)
                .containsExactly(
                        sherlockHolmes.firstName(),
                        sherlockHolmes.lastName(),
                        sherlockHolmes.birth(),
                        sherlockHolmes.delivery());
    }

    @Order(6)
    @Test
    void should_update_customer() {
        as(FRANCOIS)
                .when()
                .queryParams("email", johnDoe.email().address())
                .queryParams("phone", johnDoe.phone().number())
                .patch("/{id}", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(204);

        //update
        as(FRANCOIS)
                .when()
                .queryParams("firstName", johnDoe.firstName().content(), "lastName", johnDoe.lastName().content())
                .patch("/{id}/naming", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(204);

        //update
        as(FRANCOIS)
                .when()
                .queryParams("birth", johnDoe.birth().toISO())
                .queryParams("gender", johnDoe.gender())
                .patch("/{id}/definition", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(204);

        //update
        as(FRANCOIS)
                .when()
                .queryParams("email", johnDoe.email().address())
                .queryParams("phone", johnDoe.phone().number())
                .patch("/{id}/connection", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(204);

        //update
        var delivery = "%s,%s,%s,%s,%s".formatted(johnDoe.delivery().streetNo(), johnDoe.delivery().zip(), johnDoe.delivery().city(), johnDoe.delivery().region(), johnDoe.delivery().country());
        as(FRANCOIS)
                .when()
                .queryParams("delivery", delivery)
                .patch("/{id}/location", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(204);

        //get
        assertThat(
                as(FRANCOIS)
                        .when()
                        .get("/{id}", Map.of("id", id.id()))
                        .then()
                        .log().all()
                        .statusCode(200)
                        .extract().jsonPath().getObject("", CustomerDto.class))
                .extracting(
                        CustomerDto::firstName,
                        CustomerDto::lastName,
                        CustomerDto::birth,
                        CustomerDto::delivery,
                        CustomerDto::email,
                        CustomerDto::phone)
                .containsExactly(
                        johnDoe.firstName(),
                        johnDoe.lastName(),
                        johnDoe.birth(),
                        johnDoe.delivery(),
                        johnDoe.email(),
                        johnDoe.phone());
    }

    @Order(7)
    @Test
    void should_remove_customer() {
        //remove
        as(FRANCOIS)
                .when()
                .queryParams("force", "true")
                .delete("/{id}", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(204);

        as(FRANCOIS)
                .when()
                .get("/{id}", Map.of("id", id.id()))
                .then()
                .log().all()
                .statusCode(404);
    }
}