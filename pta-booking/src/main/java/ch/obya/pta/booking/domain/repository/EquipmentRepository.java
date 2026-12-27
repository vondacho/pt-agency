package ch.obya.pta.booking.domain.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.domain.vo.EquipmentReport;
import ch.obya.pta.booking.domain.vo.EquipmentReport.Settlement;

/** The equipment of the current business, and its history. */
public interface EquipmentRepository {

    /** A kind of equipment as changed, and the line that tells it; null: nothing to tell. */
    record Changed(Equipment equipment, EquipmentEntry entry) {
    }

    Uni<List<Equipment>> findAll();

    /** Null when unknown. */
    Uni<Equipment> findOne(UUID id);

    /** False when the id is taken. */
    Uni<Boolean> add(Equipment equipment);

    /** Changes it, one change after the other, and writes its line: both or none. Null when unknown. */
    Uni<Equipment> change(UUID id, Function<Equipment, Changed> change);

    /** The latest lines first; those of one piece by its number (null: all). */
    Uni<List<EquipmentEntry>> history(UUID id, Integer piece, int most);

    /** Writes down a use, once: false when it is (by its id), or when the equipment is unknown. */
    Uni<Boolean> use(EquipmentEntry entry);

    /** Its uses between the days, in their order. */
    Uni<List<EquipmentEntry>> uses(UUID id, LocalDate from, LocalDate to);

    /** False when the equipment is unknown. */
    Uni<Boolean> report(EquipmentReport report);

    /** Those not settled yet, the oldest first. */
    Uni<List<EquipmentReport>> openReports();

    /** Settles a report once, with the change it leads to (null: none): both or none. Null when unknown. */
    Uni<EquipmentReport> settle(UUID report, Settlement settlement, Function<Equipment, Changed> change);

    /** Removes one without a history nor a report; false when it has one. */
    Uni<Boolean> remove(UUID id);
}
