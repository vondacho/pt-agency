package ch.obya.pta.training.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Program;

/** The current business's programmes. */
public interface ProgramRepository {

    /**
     * @param customer a client's only; {@code null} with {@code templates}: the templates; both absent: all
     * @param status   of this status only
     */
    Uni<List<Program>> find(UUID customer, boolean templates, Program.Status status);

    /** {@code null} when unknown in this business. */
    Uni<Program> findOne(UUID id);

    Uni<Program> save(Program program);

    Uni<Boolean> remove(UUID id);

    /** Erases a client's programmes (they leave the business). */
    Uni<Long> eraseOf(UUID customer);
}
