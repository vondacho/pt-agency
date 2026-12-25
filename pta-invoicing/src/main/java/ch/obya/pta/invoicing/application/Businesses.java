package ch.obya.pta.invoicing.application;

import java.util.Optional;

import io.smallrye.mutiny.Uni;

/** The businesses of the platform, as pta-tenant registers them. */
public interface Businesses {

    /** The current business's currency (ISO code); empty when pta-tenant does not know the business. */
    Uni<Optional<String>> currency();

    /** Whether the current business is a demo one (made-up content): no online payment. */
    Uni<Boolean> demo();

    /** Whether the business is a demo one; false when pta-tenant does not know it. */
    Uni<Boolean> demo(String business);
}
