package ch.obya.pta.booking.infrastructure.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;


import io.quarkus.test.junit.QuarkusTest;

/** The expired holds of every business are removed, each in its own business; a hold still running stays. */
@QuarkusTest
class HoldCleanupTest {

    @Inject
    HoldCleanup cleanup;

    @Inject
    SeedWriter seeds;

    @Inject
    ch.obya.pta.booking.domain.repository.SessionRepository sessions;

    @Inject
    ch.obya.pta.common.tenant.Tenants tenants;

    @Test
    void expired_holds_of_each_business_are_removed() {
        var day = LocalDate.now().plusDays(40);
        var francois = hold("e0000000-0000-0000-0000-000000000001", DevSeed.FRANCOIS, day, Instant.now().minusSeconds(60));
        var luisa = hold("e0000000-0000-0000-0000-000000000002", DevSeed.LUISA, day, Instant.now().minusSeconds(60));
        var running = hold("e0000000-0000-0000-0000-000000000003", DevSeed.LUISA, day, Instant.now().plusSeconds(600));
        seeds.sessions(List.of(francois, luisa, running)).await().indefinitely();

        cleanup.run().await().indefinitely();

        assertThat(find(DevSeed.FRANCOIS, francois.id)).isNull();
        assertThat(find(DevSeed.LUISA, luisa.id)).isNull();
        assertThat(find(DevSeed.LUISA, running.id)).isNotNull();
    }

    private Object find(String business, String id) {
        return tenants.run(ch.obya.pta.common.tenant.TenantId.of(business),
                () -> sessions.findOne(new ch.obya.pta.booking.domain.vo.SessionId(java.util.UUID.fromString(id)))).await().indefinitely();
    }

    private static ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument hold(String id, String tenant, LocalDate day, Instant until) {
        var s = DevSeed.session(id, DevSeed.PERSONAL, "Held", day, "07:00", "08:00", 60, "Studio A", 1, 1);
        s.tenantId = tenant;
        s.instructorId = DevSeed.LEA;
        s.format = ch.obya.pta.booking.domain.vo.Format.GYM;
        s.people = 1;
        s.heldFor = "20000000-0000-0000-0000-000000000009";
        s.heldUntil = until;
        return s;
    }
}
