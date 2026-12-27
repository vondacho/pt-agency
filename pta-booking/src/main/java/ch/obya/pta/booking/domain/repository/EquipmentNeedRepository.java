package ch.obya.pta.booking.domain.repository;

import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.vo.EquipmentNeeds;

/** What the current business's classes need of its equipment. */
public interface EquipmentNeedRepository {

    /** Of the classes that need some. */
    Uni<List<EquipmentNeeds>> findAll();

    /** Replaces what the class needs; nothing: forgets it. */
    Uni<Void> save(EquipmentNeeds needs);

    /** The businesses whose classes need some: their usage is written for each of them. Not scoped to the current one. */
    Uni<List<String>> businesses();
}
