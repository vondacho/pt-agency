package ch.obya.pta.shopping.infrastructure;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * What Jackson reads and writes outside the REST endpoints (which Quarkus registers itself), by name (some are not
 * public): the documents stored as JSON (pta-storage), their nested classes and the domain types they hold, and the
 * messages kept or received as JSON. A native image keeps the reflection data of these classes only. A new document
 * class goes here too.
 */
@RegisterForReflection(classNames = {
        "ch.obya.pta.shopping.domain.vo.AppointmentDetails$Format",
        "ch.obya.pta.shopping.infrastructure.data.postgresql.ArticleDocument",
        "ch.obya.pta.shopping.infrastructure.data.postgresql.ArticleDocument$ContentDocument",
        "ch.obya.pta.shopping.infrastructure.data.postgresql.ArticleDocument$Format",
        "ch.obya.pta.shopping.infrastructure.data.postgresql.ArticleDocument$Translated"
})
public final class NativeReflection {

    private NativeReflection() {
    }
}
