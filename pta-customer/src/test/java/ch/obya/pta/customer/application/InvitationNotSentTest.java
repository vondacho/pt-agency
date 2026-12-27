package ch.obya.pta.customer.application;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.vo.InvitationSettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** The mail server refuses: the address can be invited again, and the link it had works still. */
@QuarkusTest
class InvitationNotSentTest {

    static final Duration AWAIT = Duration.ofSeconds(10);

    @InjectMock
    InvitationMail mail;
    @InjectMock
    BusinessDirectory directory;
    @Inject
    InvitationService service;
    @Inject
    InvitationRepository invitations;
    @Inject
    Tenants tenants;

    @Test
    void leaves_things_as_they_were() {
        var business = TenantId.of("silent-" + System.nanoTime());
        when(directory.current()).thenReturn(Uni.createFrom().item(
                new BusinessDirectory.Business("Silent", "silent.test", List.of("en"), "en", null, false)));
        var owner = new Inviter(Inviter.Kind.OWNER, "account-1", "Lia");
        tenants.run(business, () -> invitations.save(new InvitationSettings(List.of(UUID.randomUUID()), false, 5, 5, 5))).await().atMost(AWAIT);

        when(mail.send(any(), any(), any())).thenReturn(Uni.createFrom().failure(new IllegalStateException("550 no such user")));
        assertThatThrownBy(() -> tenants.run(business, () -> service.invite("guest@example.test", "en", owner)).await().atMost(AWAIT))
                .isInstanceOfSatisfying(Problem.Exception.class, p -> assertThat(p.code()).isEqualTo("InvitationNotSent"));
        assertThat(tenants.run(business, () -> invitations.all()).await().atMost(AWAIT)).isEmpty();

        when(mail.send(any(), any(), any())).thenReturn(Uni.createFrom().voidItem());
        var sent = tenants.run(business, () -> service.invite("guest@example.test", "en", owner)).await().atMost(AWAIT);
        when(mail.send(any(), any(), any())).thenThrow(new IllegalStateException("no template"));
        assertThatThrownBy(() -> tenants.run(business, () -> service.invite("guest@example.test", "en", owner)).await().atMost(AWAIT))
                .isInstanceOf(Problem.Exception.class);
        assertThat(tenants.run(business, () -> invitations.all()).await().atMost(AWAIT))
                .singleElement().satisfies(i -> {
                    assertThat(i.id()).isEqualTo(sent.id());
                    assertThat(i.status()).isEqualTo(Invitation.Status.SENT);
                });
    }
}
