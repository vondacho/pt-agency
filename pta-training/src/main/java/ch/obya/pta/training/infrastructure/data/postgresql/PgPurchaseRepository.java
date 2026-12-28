package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Where;
import ch.obya.pta.training.application.PurchaseRepository;
import ch.obya.pta.training.domain.Purchase;

/** The packs customers bought, in PostgreSQL. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgPurchaseRepository implements PurchaseRepository {

    @Inject
    TrainingTables tables;

    @Override
    public Uni<List<Purchase>> of(UUID customer) {
        return tables.purchases().list(tables.business(), Where.of("data->>'customer' = ?", customer.toString()), "(data->>'at')::timestamptz desc")
                .map(l -> l.stream().map(PurchaseDocument::toDomain).toList());
    }

    @Override
    public Uni<Purchase> add(Purchase purchase) {
        var d = PurchaseDocument.of(tables.business(), purchase);
        return tables.purchases().find(tables.business(), d.id).flatMap(held -> held != null
                ? Uni.createFrom().item(held.toDomain())
                : tables.purchases().put(tables.business(), d.id, d).replaceWith(purchase));
    }

    @Override
    public Uni<Boolean> soldExercise(UUID exercise) {
        return tables.purchases().count(tables.business(), Where.of("jsonb_exists(data->'exercises', ?)", exercise.toString())).map(n -> n > 0);
    }

    @Override
    public Uni<Boolean> sold(UUID pack) {
        return tables.purchases().list(tables.business(), Where.of("data->>'pack' = ?", pack.toString()), null).map(l -> !l.isEmpty());
    }
}
