package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Tuple;

import ch.obya.pta.booking.application.AgendaLock;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.common.tenant.TenantContext;

/**
 * An instructor's day, claimed by raising its version (table {@code booking.agenda}): of two bookings in the same day
 * at once, the second's claim fails. The MongoDB lock replaces it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgAgendaLock implements AgendaLock {

    @Inject
    Pool pool;

    @Inject
    TenantContext tenant;

    @Override
    public Uni<Long> version(InstructorId instructor, LocalDate day) {
        return pool.preparedQuery("select version from booking.agenda where tenant_id = $1 and instructor_id = $2 and day = $3")
                .execute(Tuple.of(tenant.current().value(), instructor.id().toString(), day))
                .map(rows -> rows.iterator().hasNext() ? rows.iterator().next().getLong(0) : 0L);
    }

    @Override
    public Uni<Void> claim(InstructorId instructor, LocalDate day, long version) {
        var key = Tuple.of(tenant.current().value(), instructor.id().toString(), day, version);
        var sql = version == 0
                ? "insert into booking.agenda (tenant_id, instructor_id, day, version) values ($1, $2, $3, $4 + 1) on conflict do nothing"
                : "update booking.agenda set version = version + 1 where tenant_id = $1 and instructor_id = $2 and day = $3 and version = $4";
        return pool.preparedQuery(sql).execute(key)
                .invoke(rows -> {
                    if (rows.rowCount() == 0) throw (RuntimeException) BookingProblem.SlotNotFree.toException().get();
                })
                .replaceWithVoid();
    }
}
