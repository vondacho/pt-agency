package ch.obya.pta.booking.infrastructure.web;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.ArticleStore;
import ch.obya.pta.booking.application.CustomerProfile;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.Subscription;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import ch.obya.pta.common.domain.vo.Validity;

import static ch.obya.pta.booking.Tenancy.FRANCOIS;
import static ch.obya.pta.booking.Tenancy.as;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Appointments through the real service and repositories (the storage from Dev Services), in the free slots of the seeded
 * coach (Léa: weekdays 07:00-12:00 and 14:00-20:00, 30 minutes between sessions, home visits at 10xx), with the
 * participant's subscriptions (pta-customer) and the services' terms (pta-shopping) mocked. Each test books on its own
 * Monday, far from the seeded sessions.
 */
@QuarkusTest
class AppointmentFlowTest {

    static final ArticleId PERSONAL_TRAINING = new ArticleId(UUID.fromString("10000000-0000-0000-0000-000000000001"));
    static final ArticleId TOGETHER = new ArticleId(UUID.fromString("10000000-0000-0000-0000-000000000005"));
    static final ArticleId PT_10X = new ArticleId(UUID.fromString("50000000-0000-0000-0000-000000000002"));
    static final String STUDIO = "70000000-0000-0000-0000-000000000001";

    @InjectMock
    CustomerProfile customerProfile;

    @jakarta.inject.Inject
    ch.obya.pta.booking.infrastructure.data.SeedWriter seeds;

    @jakarta.inject.Inject
    ch.obya.pta.booking.application.BookingService bookings;

    @InjectMock
    ArticleStore articleStore;

    @BeforeEach
    void services() {
        when(articleStore.appointmentOf(PERSONAL_TRAINING)).thenReturn(Uni.createFrom().item(new ArticleStore.AppointmentTerms(
                "Personal training", Duration.ofHours(1), Set.of(Format.HOME, Format.REMOTE, Format.GYM), 1)));
        when(articleStore.appointmentOf(TOGETHER)).thenReturn(Uni.createFrom().item(new ArticleStore.AppointmentTerms(
                "Training together", Duration.ofHours(1), Set.of(Format.HOME, Format.GYM), 4)));
        when(articleStore.eligibleSubscriptionsFor(any())).thenReturn(Multi.createFrom().item(PT_10X));
        when(articleStore.cancellationHoursOf(any())).thenReturn(Uni.createFrom().item(24));
    }

    /** A Monday of its own for each test, months ahead. */
    private static LocalDate monday(int weeksAhead) {
        return LocalDate.now().plusWeeks(weeksAhead).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
    }

    private UUID holdsPack(LocalDate day) {
        var participant = UUID.randomUUID();
        when(customerProfile.validSubscriptionsOf(eq(new ParticipantId(participant)), any())).thenReturn(Multi.createFrom().item(
                new Subscription(SubscriptionId.create(), PT_10X, new Validity(day.minusMonths(1), day.plusMonths(1)))));
        return participant;
    }

    private io.restassured.response.ValidatableResponse book(UUID participant, ArticleId article, String format, String start,
                                                              int people, String extra) {
        return as(FRANCOIS).contentType("application/json")
                .body("""
                        {"article":"%s","format":"%s","start":"%s","participant":"%s","people":%d%s}"""
                        .formatted(article.id(), format, start, participant, people, extra))
                .when().post("/appointments").then();
    }

    private io.restassured.response.ValidatableResponse slots(ArticleId article, String format, LocalDate day) {
        return as(FRANCOIS).queryParam("article", article.id()).queryParam("format", format)
                .queryParam("from", day.toString()).queryParam("to", day.toString())
                .when().get("/appointments/slots").then().statusCode(200);
    }

    @Test
    void a_home_session_is_booked_in_a_free_slot_which_is_then_taken_with_its_travel_time() {
        var day = monday(20);
        slots(PERSONAL_TRAINING, "HOME", day)
                .body("start", hasItem(day + "T07:00:00"), "start", hasItem(day + "T09:00:00"), "start", hasItem(day + "T19:00:00"))
                .body("start", not(hasItem(day + "T11:30:00")));
        var client = holdsPack(day);

        book(client, PERSONAL_TRAINING, "HOME", day + "T09:00:00", 1, ",\"address\":\"Rue du Port 3\",\"postcode\":\"1006\"")
                .statusCode(201)
                .body("title", equalTo("Personal training"), "format", equalTo("HOME"), "location", equalTo("Rue du Port 3, 1006"),
                        "participantBooking", equalTo("DONE"), "meetingUrl", nullValue());

        // 09:00-10:00 at home, 30 minutes to travel on each side: 08:00 to 10:00 are no longer offered
        slots(PERSONAL_TRAINING, "HOME", day)
                .body("start", hasItem(day + "T07:30:00"), "start", hasItem(day + "T10:30:00"))
                .body("start", not(hasItem(day + "T08:00:00")), "start", not(hasItem(day + "T09:00:00")), "start", not(hasItem(day + "T10:00:00")));

        // the same slot again: taken
        book(holdsPack(day), PERSONAL_TRAINING, "HOME", day + "T09:00:00", 1, ",\"address\":\"Rue X 1\",\"postcode\":\"1003\"")
                .statusCode(409).body("code", equalTo("SlotNotFree"));
    }

    @Test
    void home_sessions_only_in_the_coachs_area_with_an_address() {
        var day = monday(21);
        var client = holdsPack(day);
        book(client, PERSONAL_TRAINING, "HOME", day + "T09:00:00", 1, ",\"address\":\"Rua Augusta 1\",\"postcode\":\"1100-054\"")
                .statusCode(422).body("code", equalTo("OutsideHomeArea"));
        book(client, PERSONAL_TRAINING, "HOME", day + "T09:00:00", 1, "")
                .statusCode(422).body("code", equalTo("AddressNeeded"));
    }

    @Test
    void a_remote_session_has_its_video_room_and_stays_private() {
        var day = monday(22);
        var client = holdsPack(day);
        var id = book(client, PERSONAL_TRAINING, "REMOTE", day + "T18:00:00", 1, "")
                .statusCode(201)
                .body("location", equalTo("Online"), "meetingUrl", startsWith("https://meet.jit.si/pta-"))
                .extract().<String>path("id");

        // not in the public planning, but in the client's, and in the back office's
        as(FRANCOIS).queryParam("from", day.toString()).queryParam("to", day.toString()).when().get("/sessions")
                .then().statusCode(200).body("id", not(hasItem(id)));
        as(FRANCOIS).queryParam("from", day.toString()).queryParam("to", day.toString()).queryParam("participant", client)
                .when().get("/sessions").then().statusCode(200).body("id", hasItem(id));
        as(FRANCOIS).queryParam("from", day.toString()).queryParam("to", day.toString()).queryParam("appointments", true)
                .when().get("/sessions").then().statusCode(200).body("id", hasItem(id));
        as(FRANCOIS).queryParam("participant", UUID.randomUUID()).when().get("/sessions/{id}/details", id).then().statusCode(404);
        as(FRANCOIS).queryParam("participant", client).when().get("/sessions/{id}/details", id).then().statusCode(200);
    }

    @Test
    void a_gym_session_for_friends_takes_place_at_the_gym_up_to_the_services_maximum() {
        var day = monday(23);
        var client = holdsPack(day);
        book(client, TOGETHER, "GYM", day + "T10:00:00", 5, ",\"venue\":\"" + STUDIO + "\"")
                .statusCode(422).body("code", equalTo("TooManyPeople"));
        book(client, TOGETHER, "REMOTE", day + "T10:00:00", 2, "")
                .statusCode(422).body("code", equalTo("FormatNotOffered"));
        book(client, TOGETHER, "GYM", day + "T10:00:00", 3, "")
                .statusCode(422).body("code", equalTo("VenueNeeded"));
        book(client, TOGETHER, "GYM", day + "T10:00:00", 3, ",\"venue\":\"" + STUDIO + "\"")
                .statusCode(201).body("format", equalTo("GYM"), "people", equalTo(3), "location", equalTo("PT Agency studio"));
    }

    @Test
    void of_two_passes_the_one_ending_first_pays() {
        var day = monday(26);
        var participant = new ParticipantId(UUID.randomUUID());
        var first = new Subscription(SubscriptionId.create(), PT_10X, new Validity(day.minusMonths(1), day.plusWeeks(1)), 3);
        var last = new Subscription(SubscriptionId.create(), PT_10X, new Validity(day.minusMonths(1), day.plusMonths(2)), 3);
        for (var held : java.util.List.of(java.util.List.of(first, last), java.util.List.of(last, first))) {
            when(customerProfile.validSubscriptionsOf(eq(participant), any())).thenReturn(Multi.createFrom().iterable(held));
            org.assertj.core.api.Assertions.assertThat(bookings.subscriptionFor(PERSONAL_TRAINING, day, participant, "one")
                    .await().atMost(Duration.ofSeconds(5))).isEqualTo(first.id());
        }
    }

    @Test
    void without_a_subscription_nothing_is_booked_and_a_cancellation_frees_the_slot() {
        var day = monday(24);
        book(UUID.randomUUID(), PERSONAL_TRAINING, "GYM", day + "T11:00:00", 1, ",\"venue\":\"" + STUDIO + "\"")
                .statusCode(422).body("code", equalTo("NoActiveSubscription"));
        slots(PERSONAL_TRAINING, "GYM", day).body("start", hasItem(day + "T11:00:00"));

        var client = holdsPack(day);
        var id = book(client, PERSONAL_TRAINING, "GYM", day + "T11:00:00", 1, ",\"venue\":\"" + STUDIO + "\"")
                .statusCode(201).extract().<String>path("id");
        slots(PERSONAL_TRAINING, "GYM", day).body("start", not(hasItem(day + "T11:00:00")));

        as(FRANCOIS).when().delete("/sessions/{id}/bookings/{participant}", id, client).then().statusCode(204);
        as(FRANCOIS).queryParam("appointments", true).when().get("/sessions/{id}/details", id).then().statusCode(404);
        slots(PERSONAL_TRAINING, "GYM", day).body("start", hasItem(day + "T11:00:00"));
    }

    @Test
    void an_availability_is_defined_and_read() {
        var instructor = UUID.randomUUID();
        as(FRANCOIS).when().get("/instructors/{id}/availability", instructor).then().statusCode(404);
        as(FRANCOIS).contentType("application/json").body("""
                        {"week":[{"day":"TUESDAY","from":"06:00","to":"07:00","formats":["REMOTE"]}],
                         "daysOff":[{"from":"2027-08-01","to":"2027-08-15","note":"Holidays"}],
                         "bufferMinutes":15,"noticeMinutes":60,"stepMinutes":15,"homeAreas":["1000"]}""")
                .when().put("/instructors/{id}/availability", instructor)
                .then().statusCode(200).body("week[0].day", equalTo("TUESDAY"), "stepMinutes", equalTo(15));
        as(FRANCOIS).when().get("/instructors/{id}/availability", instructor)
                .then().statusCode(200).body("daysOff[0].note", equalTo("Holidays"), "homeAreas", hasItem("1000"));
    }

    private io.restassured.response.ValidatableResponse hold(UUID participant, String start) {
        return as(FRANCOIS).contentType("application/json")
                .body("""
                        {"article":"%s","format":"REMOTE","start":"%s","participant":"%s"}"""
                        .formatted(PERSONAL_TRAINING.id(), start, participant))
                .when().post("/appointments/holds").then();
    }

    private io.restassured.response.ValidatableResponse confirm(String session, UUID participant, String payment) {
        return as(FRANCOIS).contentType("application/json")
                .body("{\"participant\":\"%s\",\"payment\":\"%s\"}".formatted(participant, payment))
                .when().post("/appointments/{id}/confirm", session).then();
    }

    @Test
    void a_slot_held_while_paying_is_booked_once_paid_or_set_free() {
        var day = monday(25);
        var client = UUID.randomUUID(); // no pass: pays online
        var session = hold(client, day + "T18:00:00").statusCode(201)
                .body("heldUntil", org.hamcrest.Matchers.notNullValue(), "participantBooking", nullValue())
                .extract().<String>path("id");
        slots(PERSONAL_TRAINING, "REMOTE", day).body("start", not(hasItem(day + "T18:00:00")));

        confirm(session, UUID.randomUUID(), "order-x").statusCode(409).body("code", equalTo("NotAHold"));
        confirm(session, client, "order-1").statusCode(200)
                .body("participantBooking", equalTo("DONE"), "heldUntil", nullValue(), "meetingUrl", startsWith("https://"));
        confirm(session, client, "order-1").statusCode(200).body("participantBooking", equalTo("DONE")); // paid again: once

        var released = hold(client, day + "T19:00:00").statusCode(201).extract().<String>path("id");
        as(FRANCOIS).queryParam("participant", client).when().delete("/appointments/{id}/hold", released).then().statusCode(204);
        slots(PERSONAL_TRAINING, "REMOTE", day).body("start", hasItem(day + "T19:00:00"));
    }

    @Test
    void an_expired_hold_frees_its_slot_and_is_booked_only_if_still_free() {
        var day = monday(26);
        var late = UUID.randomUUID();
        var session = hold(late, day + "T18:00:00").statusCode(201).extract().<String>path("id");
        seeds.holdUntil(FRANCOIS, session, java.time.Instant.now().minusSeconds(60)).await().indefinitely();

        // the slot is free again: still free when paid, the hold is booked
        slots(PERSONAL_TRAINING, "REMOTE", day).body("start", hasItem(day + "T18:00:00"));
        confirm(session, late, "order-2").statusCode(200).body("participantBooking", equalTo("DONE"));

        // taken meanwhile by someone else: refused (the payment is refunded)
        var slow = UUID.randomUUID();
        var other = hold(slow, day + "T07:00:00").statusCode(201).extract().<String>path("id");
        seeds.holdUntil(FRANCOIS, other, java.time.Instant.now().minusSeconds(60)).await().indefinitely();
        book(holdsPack(day), PERSONAL_TRAINING, "REMOTE", day + "T07:00:00", 1, "").statusCode(201);
        confirm(other, slow, "order-3").statusCode(409).body("code", equalTo("SlotNotFree"));
    }
}
