package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Tuple;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.repository.EquipmentRepository;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * The current business's equipment in PostgreSQL: a row per kind and one per line of its history, JSONB documents
 * (pta-storage). A change locks its row: changes made at once follow each other, each with its line.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgEquipmentRepository implements EquipmentRepository {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<EquipmentDocument> equipment;
    private Documents<EquipmentEntryDocument> entries;

    @PostConstruct
    void init() {
        equipment = new Documents<>(pool, json, "booking", "equipment", EquipmentDocument.class);
        entries = new Documents<>(pool, json, "booking", "equipment_entry", EquipmentEntryDocument.class);
    }

    @Override
    public Uni<List<Equipment>> findAll() {
        return equipment.listVersioned(business(), Where.all(), "lower(data->>'name'), id")
                .map(l -> l.stream().map(v -> v.data().toDomain(v.id())).toList());
    }

    @Override
    public Uni<Equipment> findOne(UUID id) {
        return equipment.find(business(), id.toString()).onItem().ifNotNull().transform(d -> d.toDomain(id.toString()));
    }

    @Override
    public Uni<Boolean> add(Equipment added) {
        return equipment.putIfVersion(business(), added.id().toString(), EquipmentDocument.of(added), 0);
    }

    @Override
    public Uni<Equipment> change(UUID id, Function<Equipment, Changed> change) {
        // the current business, read now: the transaction's work may run out of the request's scope
        var business = business();
        var key = id.toString();
        return pool.withTransaction(tx -> tx.preparedQuery("select data::text as data from booking.equipment where tenant_id = $1 and id = $2 for update")
                .execute(Tuple.of(business, key))
                .flatMap(rows -> {
                    if (!rows.iterator().hasNext()) return Uni.createFrom().<Equipment>nullItem();
                    var changed = change.apply(json.readValue(rows.iterator().next().getString("data"), EquipmentDocument.class).toDomain(key));
                    var saved = tx.preparedQuery("update booking.equipment set version = version + 1, data = $3::text::jsonb, updated_at = now()"
                                    + " where tenant_id = $1 and id = $2")
                            .execute(Tuple.of(business, key, json.writeValueAsString(EquipmentDocument.of(changed.equipment()))));
                    return saved.flatMap(x -> changed.entry() == null ? Uni.createFrom().item(changed.equipment())
                            : tx.preparedQuery("insert into booking.equipment_entry (id, tenant_id, version, data, updated_at)"
                                            + " values ($1, $2, 1, $3::text::jsonb, now())")
                                    .execute(Tuple.of(changed.entry().id().toString(), business,
                                            json.writeValueAsString(EquipmentEntryDocument.of(changed.entry()))))
                                    .replaceWith(changed.equipment()));
                }));
    }

    @Override
    public Uni<List<EquipmentEntry>> history(UUID id, int most) {
        return entries.listVersioned(business(), Where.of("data->>'equipment' = ?", id.toString()), "data->>'day' desc, updated_at desc, id limit " + most)
                .map(l -> l.stream().map(v -> v.data().toDomain(v.id())).toList());
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        var business = business();
        // locked first: a line being written is then seen
        return pool.withTransaction(tx -> tx.preparedQuery("select id from booking.equipment where tenant_id = $1 and id = $2 for update")
                .execute(Tuple.of(business, id.toString()))
                .flatMap(x -> tx.preparedQuery("delete from booking.equipment where tenant_id = $1 and id = $2 and not exists"
                                + " (select 1 from booking.equipment_entry where tenant_id = $1 and data->>'equipment' = $2)")
                        .execute(Tuple.of(business, id.toString())))
                .map(rows -> rows.rowCount() > 0));
    }

    private String business() {
        return tenant.current().value();
    }
}
