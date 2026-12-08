package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Where;
import ch.obya.pta.training.application.LicenceRepository;
import ch.obya.pta.training.domain.Licence;

/** The packs the business holds in PostgreSQL; and, for the seller, whom it sold to. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgLicenceRepository implements LicenceRepository {

    @Inject
    TrainingTables tables;

    @Override
    public Uni<List<Licence>> held() {
        return tables.licences().list(tables.business(), Where.all(), "(data->>'at')::timestamptz desc")
                .map(l -> l.stream().map(LicenceDocument::toDomain).toList());
    }

    @Override
    public Uni<Licence> heldOf(UUID pack) {
        return tables.licences().list(tables.business(), Where.of("data->>'pack' = ?", pack.toString()), null)
                .map(l -> l.isEmpty() ? null : l.get(0).toDomain());
    }

    @Override
    public Uni<Licence> add(Licence licence) {
        var d = LicenceDocument.of(tables.business(), licence);
        return tables.licences().put(tables.business(), d.id, d).replaceWith(licence);
    }

    @Override
    public Uni<List<Sale>> sales() {
        // the seller's view: whom it sold to, not what else they hold
        return tables.licences().acrossBusinesses(Where.of("data->>'seller' = ?", tables.business()), "(data->>'at')::timestamptz desc")
                .map(l -> l.stream().map(o -> new Sale(o.tenant(), o.document().data().toDomain())).toList());
    }
}
