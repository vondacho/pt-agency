package ch.obya.pta.booking.infrastructure.messaging;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.reactive.messaging.memory.TestOutgoing;
import io.smallrye.reactive.messaging.memory.TestingConnector;
import org.eclipse.microprofile.reactive.messaging.spi.Connector;
import io.quarkiverse.reactive.messaging.nats.jetstream.client.message.PublishHeaders;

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
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** pta-booking's events on the PTA_BOOKING stream (the testing connector stands for NATS JetStream). */
@QuarkusTest
class BookingEventsTest {

    static final ArticleId PERSONAL_TRAINING = new ArticleId(UUID.fromString("10000000-0000-0000-0000-000000000001"));
    static final ArticleId PT_10X = new ArticleId(UUID.fromString("50000000-0000-0000-0000-000000000002"));

    @Inject
    @Connector(TestingConnector.CONNECTOR)
    TestingConnector connector;

    @Inject
    OutboxRelay relay;

    @Inject
    Outbox outbox;

    @InjectMock
    CustomerProfile customerProfile;

    @InjectMock
    ArticleStore articleStore;

    TestOutgoing<BookingEventMessage> sink;

    @BeforeEach
    void setUp() {
        sink = connector.outgoing("booking-events");
        sink.clear();
        when(articleStore.appointmentOf(PERSONAL_TRAINING)).thenReturn(Uni.createFrom().item(new ArticleStore.AppointmentTerms(
                "Personal training", Duration.ofHours(1), Set.of(Format.REMOTE), 1)));
        when(articleStore.eligibleSubscriptionsFor(any())).thenReturn(Multi.createFrom().item(PT_10X));
        when(articleStore.cancellationHoursOf(any())).thenReturn(Uni.createFrom().item(24));
    }

    @Test
    void a_booking_publishes_its_events_routed_by_type_the_pass_paying_for_the_session() {
        var day = LocalDate.now().plusWeeks(30).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        var participant = UUID.randomUUID();
        var pass = SubscriptionId.create();
        when(customerProfile.validSubscriptionsOf(eq(new ParticipantId(participant)), any())).thenReturn(Multi.createFrom().item(
                new Subscription(pass, PT_10X, new Validity(day.minusMonths(1), day.plusMonths(1)), 3)));

        var session = as(FRANCOIS).contentType("application/json")
                .body("""
                        {"article":"%s","format":"REMOTE","start":"%sT18:00:00","participant":"%s"}"""
                        .formatted(PERSONAL_TRAINING.id(), day, participant))
                .when().post("/appointments").then().statusCode(201).extract().<String>path("id");

        var charged = sink.sent().stream().filter(m -> m.getPayload().type().equals("SubscriptionCharged")).findFirst().orElseThrow();
        assertThat(charged.getPayload().session()).isEqualTo(UUID.fromString(session));
        assertThat(charged.getPayload().participant()).isEqualTo(participant);
        assertThat(charged.getPayload().subscription()).isEqualTo(pass.id());
        assertThat(charged.getPayload().tenant()).isEqualTo(FRANCOIS);
        assertThat(sink.sent()).extracting(m -> m.getPayload().tenant()).containsOnly(FRANCOIS);
        var headers = charged.getMetadata(PublishHeaders.class).orElseThrow();
        assertThat(headers.subject()).contains("pta.booking.SubscriptionCharged");
        assertThat(headers.messageId()).contains(charged.getPayload().id().toString());
        assertThat(sink.sent()).extracting(m -> m.getPayload().type()).contains("SessionCreated", "SessionBooked");

        sink.clear();
        as(FRANCOIS).when().delete("/sessions/{id}/bookings/{participant}", session, participant).then().statusCode(204);
        assertThat(sink.sent()).extracting(m -> m.getPayload().type())
                .contains("BookingCancelled", "SubscriptionCredited", "SessionRemoved");
    }

    @Test
    void a_pass_with_no_session_left_does_not_pay() {
        var day = LocalDate.now().plusWeeks(31).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        var participant = UUID.randomUUID();
        when(customerProfile.validSubscriptionsOf(eq(new ParticipantId(participant)), any())).thenReturn(Multi.createFrom().item(
                new Subscription(SubscriptionId.create(), PT_10X, new Validity(day.minusMonths(1), day.plusMonths(1)), 0)));

        as(FRANCOIS).contentType("application/json")
                .body("""
                        {"article":"%s","format":"REMOTE","start":"%sT18:00:00","participant":"%s"}"""
                        .formatted(PERSONAL_TRAINING.id(), day, participant))
                .when().post("/appointments").then().statusCode(422);
        assertThat(sink.sent()).isEmpty();
    }

    @Test
    void a_message_kept_in_the_outbox_is_sent_then_removed() {
        var kept = new BookingEventMessage(UUID.randomUUID(), "SubscriptionCredited", Instant.now(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID()).in("luisa-castaneda");
        outbox.keep(kept).await().indefinitely();

        relay.flush().await().indefinitely();

        assertThat(sink.sent()).filteredOn(m -> m.getPayload().id().equals(kept.id()))
                .extracting(m -> m.getPayload().tenant()).containsExactly("luisa-castaneda");
        assertThat(outbox.kept().await().indefinitely()).extracting(BookingEventMessage::id).doesNotContain(kept.id());
    }

    @Test
    void a_paid_booking_cancelled_in_time_asks_for_its_refund() {
        var day = LocalDate.now().plusWeeks(32).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        var client = UUID.randomUUID();
        var session = as(FRANCOIS).contentType("application/json")
                .body("""
                        {"article":"%s","format":"REMOTE","start":"%sT18:00:00","participant":"%s"}"""
                        .formatted(PERSONAL_TRAINING.id(), day, client))
                .when().post("/appointments/holds").then().statusCode(201).extract().<String>path("id");
        as(FRANCOIS).contentType("application/json").body("{\"participant\":\"%s\",\"payment\":\"order-9\"}".formatted(client))
                .when().post("/appointments/{id}/confirm", session).then().statusCode(200);
        assertThat(sink.sent()).extracting(m -> m.getPayload().type()).doesNotContain("SubscriptionCharged");

        sink.clear();
        as(FRANCOIS).when().delete("/sessions/{id}/bookings/{participant}", session, client).then().statusCode(204);
        var refund = sink.sent().stream().filter(m -> m.getPayload().type().equals("PaidBookingCancelled")).findFirst().orElseThrow();
        assertThat(refund.getPayload().payment()).isEqualTo("order-9");
        assertThat(sink.sent()).extracting(m -> m.getPayload().type()).doesNotContain("SubscriptionCredited");
    }
}
