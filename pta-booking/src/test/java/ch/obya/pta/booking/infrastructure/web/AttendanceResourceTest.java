package ch.obya.pta.booking.infrastructure.web;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
import static ch.obya.pta.booking.Tenancy.as;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;

/** The coach tells who came to a session that has started (seeded: yesterday's small group 11, a future session 1). */
@QuarkusTest
class AttendanceResourceTest {

    static final String YESTERDAY = "00000000-0000-0000-0000-000000000011";
    static final String TOMORROW = "00000000-0000-0000-0000-000000000001";

    static String participant(int n) {
        return "20000000-0000-0000-0000-%012d".formatted(n);
    }

    @Test
    void who_came_is_told_and_listed_with_the_bookings() {
        as(FRANCOIS).contentType("application/json").body("{\"attendance\":\"ATTENDED\"}")
                .when().put("/sessions/{id}/bookings/{p}/attendance", YESTERDAY, participant(3))
                .then().statusCode(200).body("attendance", equalTo("ATTENDED"), "status", equalTo("DONE"));
        as(FRANCOIS).when().get("/sessions/{id}/bookings", YESTERDAY).then().statusCode(200)
                .body("find { it.participant.id == '%s' }.attendance".formatted(participant(3)), equalTo("ATTENDED"),
                        "find { it.participant.id == '%s' }.attendance".formatted(participant(4)), nullValue());
        // cleared
        as(FRANCOIS).contentType("application/json").body("{\"attendance\":null}")
                .when().put("/sessions/{id}/bookings/{p}/attendance", YESTERDAY, participant(3))
                .then().statusCode(200).body("attendance", nullValue());
    }

    @Test
    void not_before_the_start_nor_for_the_waiting_list_nor_in_another_business() {
        as(FRANCOIS).contentType("application/json").body("{\"attendance\":\"NO_SHOW\"}")
                .when().put("/sessions/{id}/bookings/{p}/attendance", TOMORROW, participant(1))
                .then().statusCode(422);
        as(FRANCOIS).contentType("application/json").body("{\"attendance\":\"ATTENDED\"}")
                .when().put("/sessions/{id}/bookings/{p}/attendance", YESTERDAY, participant(4))
                .then().statusCode(422);
        as(FRANCOIS).contentType("application/json").body("{\"attendance\":\"ATTENDED\"}")
                .when().put("/sessions/{id}/bookings/{p}/attendance", YESTERDAY, participant(9))
                .then().statusCode(404);
        as(LUISA).contentType("application/json").body("{\"attendance\":\"ATTENDED\"}")
                .when().put("/sessions/{id}/bookings/{p}/attendance", YESTERDAY, participant(1))
                .then().statusCode(404);
    }
}
