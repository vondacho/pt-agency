package ch.obya.pta.booking.infrastructure.web;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.vo.DaysOff;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.LUISA;
import static ch.obya.pta.booking.Tenancy.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

/** Instructors rated by staff and proposed for the sessions without one; two instructors of the test's own. */
@QuarkusTest
class ProposalTest {

    static final String CLASS = SessionManagementTest.MOBILITY;

    @jakarta.inject.Inject
    AvailabilityRepository availabilities;

    @jakarta.inject.Inject
    Tenants tenants;

    private final String ada = UUID.randomUUID().toString();
    private final String bob = UUID.randomUUID().toString();

    @BeforeEach
    void register() {
        register(ada, "Ada");
        register(bob, "Bob");
    }

    @AfterEach
    void leave() {
        List.of(ada, bob).forEach(id -> as(FRANCOIS).when().delete("/instructors/{id}", id));
    }

    private static void register(String id, String name) {
        as(FRANCOIS).contentType(ContentType.JSON).body(Map.of("name", name)).when().put("/instructors/{id}", id).then().statusCode(201);
    }

    private static ValidatableResponse rate(String instructor, Map<String, Integer> scores) {
        return as(FRANCOIS).contentType(ContentType.JSON).body(Map.of("scores", scores)).when().put("/instructors/{id}/ratings", instructor).then();
    }

    private static LocalDate monday(int weeks) {
        return LocalDate.now().plusWeeks(weeks).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
    }

    private static String create(LocalDate day, int hour, String instructor) {
        var values = new HashMap<String, Object>(Map.of("articleId", CLASS, "title", "Class", "day", day.toString(),
                "start", "%02d:00:00".formatted(hour), "stop", "%02d:00:00".formatted(hour + 1), "location", "Studio"));
        values.put("instructorId", instructor);
        return as(FRANCOIS).contentType(ContentType.JSON).body(values).when().post("/sessions").then().statusCode(201).extract().path("id");
    }

    /** The test's two instructors among those proposed for the session, in order. */
    private List<Map<String, Object>> proposed(LocalDate monday, String session) {
        List<Map<String, Object>> all = as(FRANCOIS).queryParam("from", monday.toString()).queryParam("to", monday.plusDays(6).toString())
                .when().get("/sessions/proposals").then().statusCode(200)
                .extract().jsonPath().getList("find { it.session == '%s' }.candidates".formatted(session));
        return all.stream().filter(c -> List.of(ada, bob).contains(c.get("id"))).toList();
    }

    private List<Object> names(LocalDate monday, String session) {
        return proposed(monday, session).stream().map(c -> c.get("name")).toList();
    }

    @Test
    void the_better_rated_for_the_class_first_unless_they_lead_many_sessions_that_week() {
        var monday = monday(100);
        rate(bob, Map.of(CLASS, 5)).statusCode(200);
        rate(ada, Map.of(CLASS, 4, UUID.randomUUID().toString(), 5)).statusCode(200);
        var session = create(monday.plusDays(2), 9, null);
        assertThat(names(monday, session)).containsExactly("Bob", "Ada");

        for (int i = 0; i < 3; i++) create(monday.plusDays(4), 9 + i, bob);
        // another week does not count
        create(monday.plusDays(7), 9, ada);
        var candidates = proposed(monday, session);
        assertThat(candidates).extracting(c -> c.get("name")).containsExactly("Ada", "Bob");
        assertThat(candidates.get(0)).containsEntry("rating", 4).containsEntry("sessions", 0);
        assertThat(candidates.get(1)).containsEntry("rating", 5).containsEntry("sessions", 3);
    }

    @Test
    void only_those_free_then() {
        var monday = monday(104);
        var session = create(monday, 9, null);
        create(monday, 9, ada);
        assertThat(names(monday, session)).containsExactly("Bob");

        tenants.run(TenantId.of(FRANCOIS), () -> availabilities.save(new Availability(new InstructorId(UUID.fromString(bob)), List.of(),
                List.of(new DaysOff(monday, monday, "away")), null, null, null, null))).await().indefinitely();
        assertThat(names(monday, session)).isEmpty();
        // led by somebody: nothing to propose
        var led = create(monday, 15, ada);
        as(FRANCOIS).queryParam("from", monday.toString()).queryParam("to", monday.toString()).when().get("/sessions/proposals")
                .then().body("findAll { it.session == '%s' }".formatted(led), hasSize(0));
    }

    @Test
    void ratings_are_the_business_own_and_go_with_the_instructor() {
        rate(ada, Map.of(CLASS, 2)).statusCode(200).body("scores.'%s'".formatted(CLASS), equalTo(2));
        rate(ada, Map.of(CLASS, 3)).statusCode(200);
        var ofAda = "findAll { it.instructor == '%s' }".formatted(ada);
        as(FRANCOIS).when().get("/ratings").then().statusCode(200).body(ofAda + ".scores.'%s'".formatted(CLASS), containsInAnyOrder(3));
        as(LUISA).when().get("/ratings").then().statusCode(200).body(ofAda, hasSize(0));
        as(LUISA).contentType(ContentType.JSON).body(Map.of("scores", Map.of())).when().put("/instructors/{id}/ratings", ada).then().statusCode(404);

        as(FRANCOIS).when().delete("/instructors/{id}", ada).then().statusCode(204);
        as(FRANCOIS).when().get("/ratings").then().body(ofAda, hasSize(0));
    }

    @Test
    void a_rating_goes_from_1_to_5_and_a_period_has_31_days_at_most() {
        rate(ada, Map.of(CLASS, 0)).statusCode(400).body("code", equalTo("RatingInvalid"));
        rate(ada, Map.of(CLASS, 6)).statusCode(400);
        as(FRANCOIS).contentType(ContentType.JSON).body(Map.of()).when().put("/instructors/{id}/ratings", ada).then().statusCode(400);
        as(FRANCOIS).queryParam("from", "2027-01-01").queryParam("to", "2027-03-01").when().get("/sessions/proposals").then().statusCode(400);
    }
}
