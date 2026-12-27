package ch.obya.pta.training.infrastructure;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * What Jackson reads and writes outside the REST endpoints (which Quarkus registers itself), by name (some are not
 * public): the documents stored as JSON (pta-storage), their nested classes and the domain types they hold, and the
 * messages kept or received as JSON. A native image keeps the reflection data of these classes only. A new document
 * class goes here too.
 */
@RegisterForReflection(classNames = {
        "ch.obya.pta.training.infrastructure.data.postgresql.AdoptionDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.AnamnesisDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.ExerciseDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.ExerciseDocument$PictureDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.LicenceDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.PackDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.ProgramDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.ProgramDocument$BlockDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.ProgramDocument$SessionDocument",
        "ch.obya.pta.training.infrastructure.data.postgresql.PurchaseDocument"
})
public final class NativeReflection {

    private NativeReflection() {
    }
}
