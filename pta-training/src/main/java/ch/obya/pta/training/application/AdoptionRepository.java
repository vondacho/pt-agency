package ch.obya.pta.training.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Adoption;

/** The current business's adoptions of other businesses' exercises. */
public interface AdoptionRepository {

    Uni<List<Adoption>> all();

    Uni<Adoption> add(Adoption adoption);

    /** Stops using the exercise (a use; a copy is the business's own exercise); whether it was used. */
    Uni<Boolean> removeUse(UUID exercise);

    /** Forgets where a copy came from (the copy removed). */
    Uni<Void> forget(UUID exercise);
}
