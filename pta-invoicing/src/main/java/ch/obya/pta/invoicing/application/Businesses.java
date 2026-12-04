package ch.obya.pta.invoicing.application;

import java.util.Optional;

import io.smallrye.mutiny.Uni;

/** The businesses of the platform, as pta-tenant registers them. */
public interface Businesses {

    /** The current business's currency (ISO code); empty when pta-tenant does not know the business. */
    Uni<Optional<String>> currency();
}
