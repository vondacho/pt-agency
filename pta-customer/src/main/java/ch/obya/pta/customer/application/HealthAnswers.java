package ch.obya.pta.customer.application;

import java.time.Instant;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.vo.CustomerId;

/** A client's training profile and programmes (pta-training): erased with their account, never read here. */
public interface HealthAnswers {

    /** Erases what they sent before {@code before}. Fails with {@code CustomerProblem.ServiceUnavailable}: to be asked again. */
    Uni<Void> erase(CustomerId client, Instant before);

    /** Erases all that is left of them there: their programmes. Fails with {@code CustomerProblem.ServiceUnavailable}: to be asked again. */
    Uni<Void> forget(CustomerId client);
}
