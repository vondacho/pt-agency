package ch.obya.pta.booking.infrastructure.data;

import ch.obya.pta.booking.domain.repository.SessionRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import java.util.function.Supplier;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import io.quarkus.test.vertx.UniAsserter;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.util.Samples;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

import static ch.obya.pta.common.util.search.AttributeFilter.equal;
import static ch.obya.pta.common.util.search.AttributeFilter.greaterThanOrEqual;
import static ch.obya.pta.common.util.search.AttributeFilter.lessThanOrEqual;
import static org.assertj.core.api.Assertions.assertThat;

/** The storage built (PostgreSQL; MongoDB with the Maven profile mongodb): the same behaviour. */
@QuarkusTest
class SessionRepositoryAdapterTest {

    @Inject
    SessionRepository repository;

    @Inject
    Tenants tenants;

    private <T> Uni<T> asFrancois(Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of(DevSeed.FRANCOIS), work);
    }

    @RunOnVertxContext
    @Test
    void saved_session_with_bookings_should_be_found_with_the_same_state(UniAsserter asserter) {
        var session = Samples.oneSmallGroupSession.get();
        session.book(Samples.oneParticipant.get(), Samples.oneYearlySubscription.get().id());
        session.book(Samples.oneParticipant.get(), Samples.oneYearlySubscription.get().id());

        asserter.assertThat(
                () -> asFrancois(() -> repository.save(session).flatMap(repository::findOne)),
                found -> {
                    assertThat(found.id()).isEqualTo(session.id());
                    assertThat(found.articleId()).isEqualTo(session.articleId());
                    assertThat(found.state().title()).isEqualTo(session.state().title());
                    assertThat(found.state().slot()).isEqualTo(session.state().slot());
                    assertThat(found.state().quota()).isEqualTo(session.state().quota());
                    assertThat(found.bookings())
                            .extracting(Booking::id, Booking::subscription, Booking::status)
                            .containsExactlyInAnyOrderElementsOf(session.bookings().stream()
                                    .map(b -> org.assertj.core.groups.Tuple.tuple(b.id(), b.subscription(), b.status()))
                                    .toList());
                });
    }

    @RunOnVertxContext
    @Test
    void updated_session_should_drop_cancelled_bookings(UniAsserter asserter) {
        var session = Samples.oneSmallGroupSession.get();
        var participant = Samples.oneParticipant.get();
        session.book(participant, Samples.oneYearlySubscription.get().id());

        asserter.execute(() -> asFrancois(() -> repository.save(session)));
        asserter.execute(() -> session.cancel(participant));
        asserter.assertThat(
                () -> asFrancois(() -> repository.save(session.id(), session.state()).flatMap(repository::findOne)),
                found -> assertThat(found.bookings()).isEmpty());
    }

    @RunOnVertxContext
    @Test
    void sessions_should_be_found_by_day_range(UniAsserter asserter) {
        var tomorrow = LocalDate.now().plusDays(1);
        asserter.assertThat(
                () -> asFrancois(() -> repository.findByCriteria(Map.of("day", List.of(greaterThanOrEqual(tomorrow), lessThanOrEqual(tomorrow))))),
                found -> assertThat(found)
                        .extracting(Session::id)
                        .containsExactly(
                                SessionId.parse("00000000-0000-0000-0000-000000000001"),
                                SessionId.parse("00000000-0000-0000-0000-000000000002")));
    }

    @RunOnVertxContext
    @Test
    void unknown_session_should_not_be_found(UniAsserter asserter) {
        asserter.assertThat(
                () -> asFrancois(() -> repository.findOne(SessionId.create())),
                found -> assertThat(found).isNull());
        asserter.assertThat(
                () -> asFrancois(() -> repository.findByCriteria(Map.of("id", List.of(equal(SessionId.create()))))),
                found -> assertThat(found).isEmpty());
    }

    @RunOnVertxContext
    @Test
    void saving_a_session_again_should_update_its_bookings_in_place(UniAsserter asserter) {
        var session = Samples.oneSmallGroupSession.get();
        var first = Samples.oneParticipant.get();
        session.book(first, Samples.oneYearlySubscription.get().id());

        asserter.execute(() -> asFrancois(() -> repository.save(session)));
        // regression: re-saving used to re-insert the existing booking rows before deleting them
        asserter.execute(() -> session.book(Samples.oneParticipant.get(), Samples.oneYearlySubscription.get().id()));
        asserter.assertThat(
                () -> asFrancois(() -> repository.save(session).flatMap(repository::findOne)),
                found -> assertThat(found.bookings())
                        .extracting(Booking::id, Booking::status)
                        .containsExactlyInAnyOrderElementsOf(session.bookings().stream()
                                .map(b -> org.assertj.core.groups.Tuple.tuple(b.id(), b.status()))
                                .toList()));
    }

    @RunOnVertxContext
    @Test
    void session_changed_concurrently_should_not_be_overwritten(UniAsserter asserter) {
        var session = Samples.oneSmallGroupSession.get();
        asserter.execute(() -> asFrancois(() -> repository.save(session)));
        asserter.assertFailedWith(
                () -> asFrancois(() -> repository.findOne(session.id())
                        // another booking saves the same session meanwhile
                        .call(read -> repository.findOne(session.id()).flatMap(repository::save))
                        .invoke(read -> read.book(Samples.oneParticipant.get(), Samples.oneYearlySubscription.get().id()))
                        .flatMap(repository::save)),
                failure -> assertThat(failure).hasMessageContaining("was changed by another booking"));
    }

    @RunOnVertxContext
    @Test
    void a_session_read_again_after_its_save_can_be_saved_again(UniAsserter asserter) {
        var session = Samples.oneSmallGroupSession.get();
        asserter.execute(() -> asFrancois(() -> repository.save(session)));
        asserter.assertThat(
                () -> asFrancois(() -> repository.findOne(session.id())
                        .call(read -> repository.save(read))
                        .invoke(read -> read.book(Samples.oneParticipant.get(), Samples.oneYearlySubscription.get().id()))
                        .call(read -> repository.save(read))
                        .flatMap(read -> repository.findOne(session.id()))),
                found -> assertThat(found.bookings()).hasSize(1));
    }

    @RunOnVertxContext
    @Test
    void sessions_booked_by_a_participant_should_be_found_in_chronological_order(UniAsserter asserter) {
        var participant = new ch.obya.pta.booking.domain.vo.ParticipantId(java.util.UUID.fromString("20000000-0000-0000-0000-000000000004"));
        asserter.assertThat(
                () -> asFrancois(() -> repository.findBookedBy(participant, LocalDate.now())),
                found -> assertThat(found).extracting(Session::id).containsExactly(
                        SessionId.parse("00000000-0000-0000-0000-000000000002"),
                        SessionId.parse("00000000-0000-0000-0000-000000000004")));
    }

    @RunOnVertxContext
    @Test
    void removed_session_should_no_longer_be_found(UniAsserter asserter) {
        var session = Samples.onePrivateSession.get();
        asserter.execute(() -> asFrancois(() -> repository.save(session)));
        asserter.execute(() -> asFrancois(() -> repository.remove(session.id())));
        asserter.assertThat(() -> asFrancois(() -> repository.findOne(session.id())), found -> assertThat(found).isNull());
    }
}
