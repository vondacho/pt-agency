package ch.obya.pta.acceptance;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import org.eclipse.microprofile.reactive.messaging.spi.Connector;

import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.smallrye.reactive.messaging.memory.TestingConnector;

import ch.obya.pta.booking.Tenancy;
import ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage;

/** What one scenario has done so far: its sessions, the last answer, and what pta-booking announced. */
@ScenarioScope
public class World {

    /** The people of the scenarios, clients of Fabien Gérard as every module's seed and examples know them. */
    static final Map<String, String> PEOPLE = Map.of(
            "Alice", "20000000-0000-0000-0000-00000000000a",
            "Bob", "20000000-0000-0000-0000-00000000000b",
            "Nora", "20000000-0000-0000-0000-000000000001",
            // whose account is closed
            "Emma", "20000000-0000-0000-0000-00000000000f");

    /** Their passes. */
    static final Map<String, String> PASSES = Map.of(
            "Alice", "40000000-0000-0000-0000-000000000001",
            "Nora", "30000000-0000-0000-0000-000000000001");

    static final String BOOTCAMP = "10000000-0000-0000-0000-000000000003";
    static final String PERSONAL_TRAINING = "10000000-0000-0000-0000-000000000001";

    @Inject
    @Connector(TestingConnector.CONNECTOR)
    TestingConnector connector;

    // private: the steps hold a proxy of this bean, whose own fields are nobody's
    /** the sessions planned, the one spoken of first */
    private List<String> sessions = new ArrayList<>();
    private Response answer;

    List<String> sessions() {
        return sessions;
    }

    void speakOf(String session) {
        sessions = List.of(session);
    }

    /** The answer to what the scenario is about. */
    Response answer() {
        return answer;
    }

    void answered(Response response) {
        answer = response;
    }

    RequestSpecification business() {
        return Tenancy.as(Tenancy.FABIEN).contentType("application/json");
    }

    String session() {
        return sessions.getFirst();
    }

    static String id(String person) {
        return PEOPLE.get(person);
    }

    /** Plans a class; several days: a series. */
    void plan(List<LocalDate> days, String start, String stop, int seats) {
        var session = new HashMap<String, Object>(Map.of("articleId", BOOTCAMP, "title", "Bootcamp", "start", start,
                "stop", stop, "location", "City park", "maxSeats", seats));
        if (days.size() > 1) {
            sessions = business().body(Map.of("session", session, "days", days.stream().map(LocalDate::toString).toList()))
                    .post("/sessions/series").then().statusCode(201).extract().path("id");
        } else {
            session.put("day", days.getFirst().toString());
            sessions = new ArrayList<>(List.of(business().body(session).post("/sessions").then().statusCode(201).extract().<String>path("id")));
        }
    }

    /** Plans one class with these values, beside its article and title. */
    void plan(Map<String, Object> values) {
        var session = new HashMap<String, Object>(Map.of("articleId", BOOTCAMP, "title", "Bootcamp"));
        session.putAll(values);
        sessions = new ArrayList<>(List.of(business().body(session).post("/sessions").then().statusCode(201).extract().<String>path("id")));
    }

    Response book(String person, String session) {
        return business().post("/sessions/{id}/bookings/{person}", session, id(person));
    }

    /** What was announced to the other services, of this type and about this person. */
    List<BookingEventMessage> announced(String type, String person) {
        return connector.<BookingEventMessage>outgoing("booking-events").sent().stream().map(m -> m.getPayload())
                .filter(m -> m.type().equals(type) && id(person).equals(String.valueOf(m.participant()))).toList();
    }

    /** Everything of this type announced, whoever it is about. */
    List<BookingEventMessage> announced(String type) {
        return connector.<BookingEventMessage>outgoing("booking-events").sent().stream().map(m -> m.getPayload())
                .filter(m -> m.type().equals(type)).toList();
    }

    /** Only what is announced from now on counts. */
    void listen() {
        connector.outgoing("booking-events").clear();
    }
}
