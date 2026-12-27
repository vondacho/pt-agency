package ch.obya.pta.booking.infrastructure.data;

import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.EquipmentPlanService;
import ch.obya.pta.booking.domain.repository.EquipmentNeedRepository;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;

/**
 * Every hour, writes down the equipment used by the sessions up to yesterday (the coach had the day to tell who came),
 * for each business whose classes need some. It looks {@value DAYS_BACK} days back: what a stop left is caught up, and
 * nothing is written twice.
 */
@ApplicationScoped
public class EquipmentUsageJob {

    static final int DAYS_BACK = 7;

    @Inject
    EquipmentNeedRepository needs;

    @Inject
    EquipmentPlanService plan;

    @Inject
    Tenants tenants;

    @Scheduled(every = "${pta.equipment.usage-every:1h}", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public Uni<Void> run() {
        var today = LocalDate.now();
        return needs.businesses()
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list))
                .onItem().transformToUniAndConcatenate(b -> tenants.run(TenantId.of(b), () -> plan.writeUsage(today.minusDays(DAYS_BACK), today.minusDays(1))))
                .collect().last()
                .replaceWithVoid();
    }
}
