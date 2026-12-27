package ch.obya.pta.booking.infrastructure.data;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.repository.EquipmentRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentDocument;
import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentEntryDocument;

/**
 * The current business's equipment in MongoDB; with the build profile {@code mongodb} only. No transaction here: a
 * failure between a change and its line leaves the change without it.
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoEquipmentRepositoryAdapter implements EquipmentRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Equipment>> findAll() {
        return MongoEquipmentEntity.<MongoEquipmentEntity>find(tenant.filter(Filters.empty()), Sorts.ascending("data.name", "_id")).list()
                .map(l -> l.stream().map(e -> e.data.toDomain(e.id)).toList());
    }

    @Override
    public Uni<Equipment> findOne(UUID id) {
        return entity(id).onItem().ifNotNull().transform(e -> e.data.toDomain(e.id));
    }

    @Override
    public Uni<Boolean> add(Equipment added) {
        var e = new MongoEquipmentEntity();
        e.id = added.id().toString();
        e.tenantId = tenant.id();
        e.version = 1;
        e.data = EquipmentDocument.of(added);
        return e.persist().replaceWith(true)
                .onFailure(f -> f instanceof MongoWriteException w && w.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .recoverWithItem(false);
    }

    @Override
    public Uni<Equipment> change(UUID id, Function<Equipment, Changed> change) {
        return change(id, change, 5);
    }

    private Uni<Equipment> change(UUID id, Function<Equipment, Changed> change, int attempts) {
        return entity(id).flatMap(e -> {
            if (e == null) return Uni.createFrom().nullItem();
            var changed = change.apply(e.data.toDomain(e.id));
            var read = e.version;
            e.version = read + 1;
            e.data = EquipmentDocument.of(changed.equipment());
            return MongoEquipmentEntity.<MongoEquipmentEntity>mongoCollection()
                    .replaceOne(Filters.and(tenant.byId(e.id), Filters.eq("version", read)), e)
                    .flatMap(done -> {
                        if (done.getMatchedCount() == 1) return write(changed.entry()).replaceWith(changed.equipment());
                        if (attempts > 1) return change(id, change, attempts - 1);
                        return Uni.createFrom().failure(BookingProblem.EquipmentBusy.toException().get());
                    });
        });
    }

    private Uni<Void> write(EquipmentEntry entry) {
        if (entry == null) return Uni.createFrom().voidItem();
        var e = new MongoEquipmentEntryEntity();
        e.id = entry.id().toString();
        e.tenantId = tenant.id();
        e.data = EquipmentEntryDocument.of(entry);
        return e.persist().replaceWithVoid();
    }

    @Override
    public Uni<List<EquipmentEntry>> history(UUID id, int most) {
        return MongoEquipmentEntryEntity.<MongoEquipmentEntryEntity>find(tenant.filter(Filters.eq("data.equipment", id.toString())),
                        Sorts.descending("data.day", "data.at")).page(0, most).list()
                .map(l -> l.stream().map(e -> e.data.toDomain(e.id)).toList());
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        return MongoEquipmentEntryEntity.count(tenant.filter(Filters.eq("data.equipment", id.toString())))
                .flatMap(n -> n > 0 ? Uni.createFrom().item(false) : MongoEquipmentEntity.delete(tenant.byId(id.toString())).map(d -> d > 0));
    }

    private Uni<MongoEquipmentEntity> entity(UUID id) {
        return MongoEquipmentEntity.<MongoEquipmentEntity>find(tenant.byId(id.toString())).firstResult();
    }
}
