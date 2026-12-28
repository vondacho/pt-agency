package ch.obya.pta.training.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Purchase;

/** The packs the current business's customers bought. */
public interface PurchaseRepository {

    /** The customer's, the latest first. */
    Uni<List<Purchase>> of(UUID customer);

    /** Keeps it; when the customer holds the pack already, what they hold is kept as it is, and answered. */
    Uni<Purchase> add(Purchase purchase);

    /** Whether some customer bought a pack holding the exercise then. */
    Uni<Boolean> soldExercise(UUID exercise);

    /** Whether some customer bought the pack. */
    Uni<Boolean> sold(UUID pack);
}
