package ch.obya.pta.customer.application;

import java.time.Duration;
import java.time.Period;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.repository.GiftRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** The mail server refuses: a free gift is not kept, a paid one waits to be sent, a link sent before works still. */
@QuarkusTest
class GiftNotSentTest {

    static final Inviter OWNER = new Inviter(Inviter.Kind.OWNER, "account-1", "Lia");
    static final Inviter COACH = new Inviter(Inviter.Kind.COACH, "account-2", "Marco");

    @InjectMock
    GiftMail mail;
    @InjectMock
    BusinessDirectory directory;
    @InjectMock
    ArticleCatalogue catalogue;
    @Inject
    GiftService service;
    @Inject
    GiftRepository gifts;
    @Inject
    Tenants tenants;

    TenantId business;

    @BeforeEach
    void business() {
        business = TenantId.of("silent-" + System.nanoTime());
        when(directory.current()).thenReturn(Uni.createFrom().item(
                new BusinessDirectory.Business("Silent", "silent.test", List.of("en"), "en", null, false)));
        when(catalogue.termsOf(any())).thenReturn(Uni.createFrom().item(
                new ArticleCatalogue.Terms(Period.ofMonths(3), Quota.limited(10), "Card", false, false, true)));
    }

    private <T> T run(Supplier<Uni<T>> work) {
        return tenants.run(business, work).await().atMost(Duration.ofSeconds(10));
    }

    private Gift offer(Inviter by) {
        return run(() -> service.offer("guest@example.test", "en", null, UUID.randomUUID(), by));
    }

    private void refusing(boolean refusing) {
        when(mail.send(any(), any(), any())).thenReturn(refusing ? Uni.createFrom().failure(new IllegalStateException("550 no such user"))
                : Uni.createFrom().voidItem());
    }

    private void notSent(Runnable work) {
        assertThatThrownBy(work::run).isInstanceOfSatisfying(Problem.Exception.class, p -> assertThat(p.code()).isEqualTo("GiftNotSent"));
    }

    @Test
    void a_free_gift_is_not_kept() {
        refusing(true);
        notSent(() -> offer(OWNER));
        assertThat(run(gifts::all)).isEmpty();
    }

    @Test
    void a_paid_one_is_sent_when_told_again() {
        var id = offer(COACH).id();
        refusing(true);
        notSent(() -> run(() -> service.paid(id, "order-1")));
        assertThat(run(gifts::all)).singleElement().satisfies(g -> {
            assertThat(g.payment()).isEqualTo("order-1");
            assertThat(g.mailed()).isFalse();
        });
        refusing(false);
        assertThat(run(() -> service.paid(id, "order-1")).mailed()).isTrue();
    }

    @Test
    void the_link_sent_before_works_still() {
        refusing(false);
        var before = offer(OWNER);
        refusing(true);
        notSent(() -> run(() -> service.sendAgain(before.id(), "other@example.test", null)));
        assertThat(run(() -> service.one(before.id()))).isEqualTo(before);
    }
}
