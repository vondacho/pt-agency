package ch.obya.pta.booking.infrastructure.data;

import java.time.Instant;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.AppointmentService;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

/** Every few minutes, removes the expired holds of each tenant having some, one tenant after the other. */
@ApplicationScoped
public class HoldCleanup {

    @Inject
    SessionRepository sessions;

    @Inject
    AppointmentService appointments;

    @Inject
    Tenants tenants;

    @Scheduled(every = "${pta.appointments.hold-cleanup-every:5m}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public Uni<Void> run() {
        return sessions.tenantsWithExpiredHolds(Instant.now())
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(tenant -> tenants.run(TenantId.of(tenant), appointments::removeExpiredHolds))
                .collect().last()
                .replaceWithVoid();
    }
}
