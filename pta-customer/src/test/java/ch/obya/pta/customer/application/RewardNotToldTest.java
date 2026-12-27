package ch.obya.pta.customer.application;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.RewardRepository;
import ch.obya.pta.customer.domain.util.Samples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The mail server refuses: the reward stays, its e-mail is tried again each hour, for a day. */
@QuarkusTest
class RewardNotToldTest {

    @InjectMock
    RewardMail mail;
    @InjectMock
    BusinessDirectory directory;
    @Inject
    RewardService service;
    @Inject
    RewardRepository rewards;
    @Inject
    CustomerRepository customers;
    @Inject
    Tenants tenants;

    final TenantId business = TenantId.of("silent-" + System.nanoTime());

    private <T> T run(Supplier<Uni<T>> work) {
        return tenants.run(business, work).await().atMost(Duration.ofSeconds(10));
    }

    private UUID earned(Instant at) {
        var client = Samples.oneCustomer.get();
        run(() -> customers.save(client));
        var id = UUID.randomUUID();
        run(() -> rewards.add(new Reward(id, Reward.Source.INVITATION, client.id().id(), UUID.randomUUID(), Reward.Kind.SESSION, null, null, 1,
                List.of(UUID.randomUUID()), at, Reward.Status.TO_CHOOSE, null, null, false, null)));
        return id;
    }

    private void tellNow() {
        service.tell().await().atMost(Duration.ofSeconds(10));
    }

    private void told(UUID id, int times) {
        verify(mail, times(times)).send(argThat(r -> r != null && r.id().equals(id)), any(), any());
    }

    @Test
    void tries_again_an_hour_later() {
        when(directory.current()).thenReturn(Uni.createFrom().item(
                new BusinessDirectory.Business("Silent", "silent.test", List.of("en"), "en", null, false)));
        when(mail.send(any(), any(), any())).thenReturn(Uni.createFrom().failure(new IllegalStateException("451 later")));
        var id = earned(Instant.now().minusSeconds(7200));
        var old = earned(Instant.now().minus(Duration.ofHours(25)));
        tellNow();
        tellNow();
        told(id, 1);
        told(old, 0);
        assertThat(run(() -> rewards.findOne(id)).state(Instant.now())).isEqualTo(Reward.State.TO_CHOOSE);

        when(mail.send(any(), any(), any())).thenReturn(Uni.createFrom().voidItem());
        run(() -> rewards.change(id, r -> r.telling(Instant.now().minusSeconds(3601))));
        tellNow();
        tellNow();
        told(id, 2);
        assertThat(run(() -> rewards.findOne(id)).mailed()).isTrue();
    }

    @Test
    void a_demonstration_business_sends_none() {
        when(directory.current()).thenReturn(Uni.createFrom().item(
                new BusinessDirectory.Business("Demo", "demo.test", List.of("en"), "en", null, true)));
        var id = earned(Instant.now());
        tellNow();
        told(id, 0);
        assertThat(run(() -> rewards.findOne(id)).mailed()).isTrue();
    }
}
