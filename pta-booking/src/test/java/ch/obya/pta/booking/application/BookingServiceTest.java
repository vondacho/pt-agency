package ch.obya.pta.booking.application;

import java.util.Collection;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.smallrye.mutiny.helpers.test.UniAssertSubscriber;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.event.*;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.util.Samples;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.BookingId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.Subscription;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.domain.util.CommonProblem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class BookingServiceTest {

    @Mock
    EventPublisher eventPublisher;
    @Mock
    ArticleStore articleStore;
    @Mock
    CustomerProfile clientProfile;
    @Mock
    SessionRepository sessionRepository;
    @InjectMocks
    BookingService bookingService;
    @Captor
    ArgumentCaptor<Collection<Event>> eventCaptor;
    @Captor
    ArgumentCaptor<Session> persistedSessionCaptor;

    @Test
    void look_up_non_existing_session_should_fail() {
        var session = SessionId.create();

        when(sessionRepository.findOne(session)).thenReturn(Uni.createFrom().nullItem());

        var result = bookingService.findOne(session);

        result.subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitFailure()
                .assertFailedWith(CommonProblem.Exception.class, "Session %s does not exist.".formatted(session));
    }

    @Test
    void look_up_session_should_return_expected_entity() {
        var session = Samples.onePrivateSession.get();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));

        var result = bookingService.findOne(session.id()).subscribe().withSubscriber(UniAssertSubscriber.create()).getItem();

        assertThat(result.id()).isEqualTo(session.id());
    }

    @Test
    void booking_non_session_should_fail() {
        var session = SessionId.create();
        var participant = Samples.oneParticipant.get();

        when(sessionRepository.findOne(any())).thenReturn(Uni.createFrom().nullItem());

        var result = bookingService.book(session, participant);

        result.subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitFailure()
                .assertFailedWith(BookingProblem.Exception.class, "Session %s does not exist.".formatted(session));
    }

    @Test
    void booking_session_without_subscription_should_fail() {
        var session = Samples.onePrivateSession.get();
        var participant = Samples.oneParticipant.get();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));
        when(clientProfile.validSubscriptionsOf(any(), any())).thenReturn(Multi.createFrom().empty());

        var result = bookingService.book(session.id(), participant);

        result.subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitFailure()
                .assertFailedWith(BookingProblem.Exception.class,
                        "No active subscription of participant %s applies to session %s (article %s)"
                                .formatted(participant, session.id(), session.articleId()));
    }

    @Test
    void booking_session_without_compatible_subscription_should_fail() {
        var session = Samples.onePrivateSession.get();
        var participant = Samples.oneParticipant.get();
        var subscription = Samples.oneYearlySubscription.get();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));
        when(clientProfile.validSubscriptionsOf(any(), any())).thenReturn(Multi.createFrom().items(subscription));
        when(articleStore.eligibleSubscriptionsFor(any())).thenReturn(Multi.createFrom().empty());

        var result = bookingService.book(session.id(), participant);

        result.subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitFailure()
                .assertFailedWith(BookingProblem.Exception.class,
                        "No active subscription of participant %s applies to session %s (article %s)"
                                .formatted(participant, session.id(), session.articleId()));
    }

    @Test
    void booking_session_with_another_subscription_than_the_eligible_ones_should_fail() {
        var session = Samples.onePrivateSession.get();
        var participant = Samples.oneParticipant.get();
        var subscription = Samples.oneYearlySubscription.get();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));
        when(clientProfile.validSubscriptionsOf(any(), any())).thenReturn(Multi.createFrom().items(subscription));
        // shopping lists a pass the participant does not hold (regression: used to fail with a null mapping, 500)
        when(articleStore.eligibleSubscriptionsFor(any())).thenReturn(Multi.createFrom().items(ArticleId.create()));

        var result = bookingService.book(session.id(), participant);

        result.subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitFailure()
                .assertFailedWith(BookingProblem.Exception.class,
                        "No active subscription of participant %s applies to session %s (article %s)"
                                .formatted(participant, session.id(), session.articleId()));
    }

    @Test
    void a_free_pass_for_the_session_pays_before_what_was_sold() {
        var session = Samples.onePrivateSession.get();
        var sold = Samples.oneYearlySubscription.get();
        var pass = freePass(session.articleId(), 1);
        when(clientProfile.validSubscriptionsOf(any(), any())).thenReturn(Multi.createFrom().items(sold, pass));
        when(sessionRepository.findBookedBy(any(), any())).thenReturn(Uni.createFrom().item(java.util.List.of()));

        var paying = bookingService.subscriptionFor(session.articleId(), session.state().slot().dow(), Samples.oneParticipant.get(), session.id());

        assertThat(paying.await().indefinitely()).isEqualTo(pass.id());
        verifyNoInteractions(articleStore);
    }

    @Test
    void a_free_pass_used_or_for_another_session_does_not_pay() {
        var session = Samples.onePrivateSession.get();
        var other = ArticleId.create();
        when(clientProfile.validSubscriptionsOf(any(), any()))
                .thenReturn(Multi.createFrom().items(freePass(session.articleId(), 0), freePass(other, 1)));
        // even when the shop lists the other session among what gives access: a free pass is for its own only
        when(articleStore.eligibleSubscriptionsFor(any())).thenReturn(Multi.createFrom().items(other));

        bookingService.subscriptionFor(session.articleId(), session.state().slot().dow(), Samples.oneParticipant.get(), session.id())
                .subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitFailure()
                .assertFailedWith(BookingProblem.Exception.class);
    }

    @Test
    void a_free_pass_reserved_by_another_booking_waits_for_its_cancellation() {
        var article = ArticleId.create();
        var participant = Samples.oneParticipant.get();
        var pass = freePass(article, 1);
        var tomorrow = java.time.LocalDate.now().plusDays(1);
        // three are needed: the first booking is a pre-booking, which does not charge the pass yet
        var first = session(article, tomorrow);
        assertThat(first.book(participant, pass.id()).status()).isEqualTo(Booking.Status.PREBOOKED);
        when(clientProfile.validSubscriptionsOf(any(), any())).thenAnswer(i -> Multi.createFrom().item(pass));
        when(articleStore.eligibleSubscriptionsFor(any())).thenAnswer(i -> Multi.createFrom().empty());
        when(sessionRepository.findBookedBy(any(), any())).thenAnswer(i -> Uni.createFrom().item(java.util.List.of(first)));

        bookingService.subscriptionFor(article, tomorrow, participant, "another")
                .subscribe().withSubscriber(UniAssertSubscriber.create()).awaitFailure()
                .assertFailedWith(BookingProblem.Exception.class, "reserved by another booking");

        // a session sold pays for the other booking
        var sold = new Subscription(SubscriptionId.create(), ArticleId.create(), new Validity(tomorrow, tomorrow));
        when(clientProfile.validSubscriptionsOf(any(), any())).thenAnswer(i -> Multi.createFrom().items(pass, sold));
        when(articleStore.eligibleSubscriptionsFor(any())).thenAnswer(i -> Multi.createFrom().item(sold.articleId()));
        assertThat(bookingService.subscriptionFor(article, tomorrow, participant, "another").await().indefinitely()).isEqualTo(sold.id());

        // cancelled: the pass is free again
        first.cancel(participant);
        assertThat(bookingService.subscriptionFor(article, tomorrow, participant, "another").await().indefinitely()).isEqualTo(pass.id());
    }

    @Test
    void a_session_over_without_its_minimum_reserves_nothing() {
        var participant = Samples.oneParticipant.get();
        var missed = session(ArticleId.create(), java.time.LocalDate.now().minusDays(1));
        missed.book(participant, SubscriptionId.create());
        when(sessionRepository.findBookedBy(any(), any())).thenReturn(Uni.createFrom().item(java.util.List.of(missed)));

        assertThat(bookingService.reservedBy(participant).await().indefinitely()).isEmpty();
    }

    private static Session session(ArticleId article, java.time.LocalDate day) {
        return new Session(article, "Zumba",
                new Session.TimeSlot(day, java.time.LocalTime.of(10, 0), java.time.LocalTime.of(11, 0), java.time.Duration.ofHours(1)),
                Samples.onePrivateSession.get().state().location(), new ch.obya.pta.common.domain.vo.Quota(3, 10));
    }

    private static Subscription freePass(ArticleId session, int left) {
        var today = java.time.LocalDate.now();
        return new Subscription(SubscriptionId.create(), session, new Validity(today, today.plusMonths(1)), left, true);
    }

    @Test
    void booking_session_return_booking_entity_and_charge_subscription() {
        var session = Samples.onePrivateSession.get();
        var participant = Samples.oneParticipant.get();
        var subscription = Samples.oneYearlySubscription.get();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));
        when(clientProfile.validSubscriptionsOf(any(), any())).thenReturn(Multi.createFrom().items(subscription));
        when(articleStore.eligibleSubscriptionsFor(any())).thenReturn(Multi.createFrom().items(subscription.articleId()));
        when(eventPublisher.publish(anyCollection())).thenReturn(Uni.createFrom().voidItem());

        var result = bookingService.book(session.id(), participant);

        var booking = result.subscribe().withSubscriber(UniAssertSubscriber.create()).awaitItem().getItem();
        assertThat(booking.id()).isEqualTo(new BookingId(session.id(), participant));
        assertThat(booking.status()).isEqualTo(Booking.Status.DONE);

        verify(sessionRepository, times(1)).save(persistedSessionCaptor.capture());
        assertThat(persistedSessionCaptor.getValue().id()).isEqualTo(session.id());

        verify(eventPublisher, times(1)).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue())
                .usingRecursiveFieldByFieldElementComparatorIgnoringFields("timestamp")
                .containsExactlyInAnyOrder(
                    new SessionBooked(session.id(), participant),
                    new SubscriptionCharged(session.id(), subscription.id(), participant));
    }

    @Test
    void booking_full_session_return_one_booking_with_status_waiting() {
        var session = Samples.onePrivateSession.get();
        session.book(Samples.oneParticipant.get(), Samples.oneYearlySubscription.get().id());
        session.domainEvents();

        var participant = Samples.oneParticipant.get();
        var subscription = Samples.oneYearlySubscription.get();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));
        when(clientProfile.validSubscriptionsOf(any(), any())).thenReturn(Multi.createFrom().items(subscription));
        when(articleStore.eligibleSubscriptionsFor(any())).thenReturn(Multi.createFrom().items(subscription.articleId()));
        when(eventPublisher.publish(anyCollection())).thenReturn(Uni.createFrom().voidItem());

        var result = bookingService.book(session.id(), participant);

        var booking = result.subscribe().withSubscriber(UniAssertSubscriber.create()).awaitItem().getItem();
        assertThat(booking.id()).isEqualTo(new BookingId(session.id(), participant));
        assertThat(booking.status()).isEqualTo(Booking.Status.WAITING);

        verify(sessionRepository, times(1)).save(persistedSessionCaptor.capture());
        assertThat(persistedSessionCaptor.getValue().id()).isEqualTo(session.id());

        verify(eventPublisher, times(1)).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue())
                .usingRecursiveFieldByFieldElementComparatorIgnoringFields("timestamp")
                .containsExactly(new ParticipantWaitlisted(session.id(), participant));
    }

    @Test
    void cancelling_booking_credits_used_subscription() {
        var session = Samples.onePrivateSession.get();
        var participant = Samples.oneParticipant.get();
        var subscription = Samples.oneYearlySubscription.get();
        session.book(participant, subscription.id());
        session.domainEvents();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));
        when(articleStore.cancellationHoursOf(session.articleId())).thenReturn(Uni.createFrom().nullItem());
        when(eventPublisher.publish(anyCollection())).thenReturn(Uni.createFrom().voidItem());

        var result = bookingService.cancel(session.id(), participant);

        result.subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitItem()
                .assertCompleted();

        verify(sessionRepository, times(1)).save(persistedSessionCaptor.capture());
        assertThat(persistedSessionCaptor.getValue().id()).isEqualTo(session.id());

        verify(eventPublisher, times(1)).publish(eventCaptor.capture());
        assertThat(eventCaptor.getValue())
                .usingRecursiveFieldByFieldElementComparatorIgnoringFields("timestamp")
                .containsExactlyInAnyOrder(
                    new BookingCancelled(session.id(), participant),
                    new SubscriptionCredited(session.id(), subscription.id(), participant));
    }

    @Test
    void cancelling_a_booked_seat_after_the_course_deadline_should_fail() {
        var session = Samples.onePrivateSession.get();
        var participant = Samples.oneParticipant.get();
        session.book(participant, Samples.oneYearlySubscription.get().id());
        session.domainEvents();

        when(sessionRepository.findOne(session.id())).thenReturn(Uni.createFrom().item(session));
        // a deadline long before the session's start: cancellation is closed
        when(articleStore.cancellationHoursOf(session.articleId())).thenReturn(Uni.createFrom().item(24 * 365));

        bookingService.cancel(session.id(), participant)
                .subscribe().withSubscriber(UniAssertSubscriber.create())
                .awaitFailure();
        assertThat(session.findBooking(participant)).isPresent();
        verify(sessionRepository, times(0)).save(any(Session.class));
    }
}
