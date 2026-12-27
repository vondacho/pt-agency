package ch.obya.pta.booking.domain.repository;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;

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

    /** The latest lines first. */
    Uni<List<EquipmentEntry>> history(UUID id, int most);

    /** Removes one without a history; false when it has one. */
    Uni<Boolean> remove(UUID id);
}
