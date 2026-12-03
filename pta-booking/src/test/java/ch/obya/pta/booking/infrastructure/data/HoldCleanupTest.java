package ch.obya.pta.booking.infrastructure.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import com.mongodb.client.model.Filters;

import io.quarkus.test.junit.QuarkusTest;

/** The expired holds of every business are removed, each in its own business; a hold still running stays. */
@QuarkusTest
class HoldCleanupTest {

    @Inject
    HoldCleanup cleanup;

    @Test
    void expired_holds_of_each_business_are_removed() {
        var day = LocalDate.now().plusDays(40);
        var francois = hold("e0000000-0000-0000-0000-000000000001", DevSeed.FRANCOIS, day, Instant.now().minusSeconds(60));
        var luisa = hold("e0000000-0000-0000-0000-000000000002", DevSeed.LUISA, day, Instant.now().minusSeconds(60));
        var running = hold("e0000000-0000-0000-0000-000000000003", DevSeed.LUISA, day, Instant.now().plusSeconds(600));
        var ids = List.of(francois.id, luisa.id, running.id);
        MongoSessionEntity.delete(Filters.in("_id", ids))
                .flatMap(n -> MongoSessionEntity.persist(List.of(francois, luisa, running)))
                .await().indefinitely();

        cleanup.run().await().indefinitely();

        assertThat(MongoSessionEntity.<MongoSessionEntity>find(Filters.in("_id", ids)).list().await().indefinitely())
                .extracting(s -> s.id).containsExactly(running.id);
    }

    private static MongoSessionEntity hold(String id, String tenant, LocalDate day, Instant until) {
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
