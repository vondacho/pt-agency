package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.time.LocalDate;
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
import io.vertx.mutiny.sqlclient.SqlConnection;
import io.vertx.mutiny.sqlclient.Tuple;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.repository.EquipmentRepository;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.domain.vo.EquipmentReport;
import ch.obya.pta.booking.domain.vo.EquipmentReport.Settlement;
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
    private Documents<EquipmentReportDocument> reports;

    @PostConstruct
    void init() {
        equipment = new Documents<>(pool, json, "booking", "equipment", EquipmentDocument.class);
        entries = new Documents<>(pool, json, "booking", "equipment_entry", EquipmentEntryDocument.class);
        reports = new Documents<>(pool, json, "booking", "equipment_report", EquipmentReportDocument.class);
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
        return pool.withTransaction(tx -> change(tx, business, id.toString(), change));
    }

    private Uni<Equipment> change(SqlConnection tx, String business, String key, Function<Equipment, Changed> change) {
        return tx.preparedQuery("select data::text as data from booking.equipment where tenant_id = $1 and id = $2 for update")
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
                });
    }

    @Override
    public Uni<Boolean> use(EquipmentEntry entry) {
        return insertFor("equipment_entry", entry.equipment(), entry.id(), EquipmentEntryDocument.of(entry));
    }

    @Override
    public Uni<Boolean> report(EquipmentReport report) {
        return insertFor("equipment_report", report.equipment(), report.id(), EquipmentReportDocument.of(report));
    }

    /** Once, by its id, and for equipment there is: not removed meanwhile. */
    private Uni<Boolean> insertFor(String table, UUID equipment, UUID id, Object document) {
        return pool.preparedQuery("insert into booking." + table + " (id, tenant_id, version, data, updated_at)"
                        + " select $1, tenant_id, 1, $4::text::jsonb, now() from booking.equipment where tenant_id = $2 and id = $3 for share"
                        + " on conflict (id) do nothing")
                .execute(Tuple.of(id.toString(), business(), equipment.toString(), json.writeValueAsString(document)))
                .map(rows -> rows.rowCount() > 0);
    }

    @Override
    public Uni<List<EquipmentEntry>> uses(UUID id, LocalDate from, LocalDate to) {
        return entries.listVersioned(business(), Where.of("data->>'equipment' = ? and data->>'day' >= ? and data->>'day' <= ? and data->>'kind' = 'USED'",
                        id.toString(), from.toString(), to.toString()), "data->>'day', updated_at, id")
                .map(l -> l.stream().map(v -> v.data().toDomain(v.id())).toList());
    }

    @Override
    public Uni<List<EquipmentReport>> openReports() {
        return reports.listVersioned(business(), Where.of("data->>'outcome' is null"), "data->>'at', id")
                .map(l -> l.stream().map(v -> v.data().toDomain(v.id())).toList());
    }

    @Override
    public Uni<EquipmentReport> settle(UUID report, Settlement settlement, Function<Equipment, Changed> change) {
        var business = business();
        var key = report.toString();
        return pool.withTransaction(tx -> tx.preparedQuery("select data::text as data from booking.equipment_report where tenant_id = $1 and id = $2 for update")
                .execute(Tuple.of(business, key))
                .flatMap(rows -> {
                    if (!rows.iterator().hasNext()) return Uni.createFrom().<EquipmentReport>nullItem();
                    var settled = json.readValue(rows.iterator().next().getString("data"), EquipmentReportDocument.class).toDomain(key).settle(settlement);
                    var changed = change == null ? Uni.createFrom().<Equipment>nullItem() : change(tx, business, settled.equipment().toString(), change);
                    return changed.flatMap(x -> tx.preparedQuery("update booking.equipment_report set version = version + 1, data = $3::text::jsonb,"
                                    + " updated_at = now() where tenant_id = $1 and id = $2")
                            .execute(Tuple.of(business, key, json.writeValueAsString(EquipmentReportDocument.of(settled))))).replaceWith(settled);
                }));
    }

    @Override
    public Uni<List<EquipmentEntry>> history(UUID id, Integer piece, int most) {
        var lines = piece == null ? Where.of("data->>'equipment' = ?", id.toString())
                : Where.of("data->>'equipment' = ? and data->'pieces' @> ?::text::jsonb", id.toString(), piece.toString());
        return entries.listVersioned(business(), lines, "data->>'day' desc, updated_at desc, id limit " + most)
                .map(l -> l.stream().map(v -> v.data().toDomain(v.id())).toList());
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        var business = business();
        // locked first: a line being written is then seen
        return pool.withTransaction(tx -> tx.preparedQuery("select id from booking.equipment where tenant_id = $1 and id = $2 for update")
                .execute(Tuple.of(business, id.toString()))
                .flatMap(x -> tx.preparedQuery("delete from booking.equipment where tenant_id = $1 and id = $2 and not exists"
                                + " (select 1 from booking.equipment_entry where tenant_id = $1 and data->>'equipment' = $2) and not exists"
                                + " (select 1 from booking.equipment_report where tenant_id = $1 and data->>'equipment' = $2)")
                        .execute(Tuple.of(business, id.toString())))
                .map(rows -> rows.rowCount() > 0));
    }

    private String business() {
        return tenant.current().value();
    }
}
