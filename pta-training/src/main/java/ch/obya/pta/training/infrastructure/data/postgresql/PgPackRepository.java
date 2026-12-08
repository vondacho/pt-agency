package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Where;
import ch.obya.pta.training.application.PackRepository;
import ch.obya.pta.training.domain.Pack;

/** The business's packs in PostgreSQL, latest changed first. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgPackRepository implements PackRepository {

    @Inject
    TrainingTables tables;

    @Override
    public Uni<List<Pack>> all() {
        return tables.packs().list(tables.business(), Where.all(), "(data->>'updatedAt')::timestamptz desc")
                .map(l -> l.stream().map(PackDocument::toDomain).toList());
    }

    @Override
    public Uni<Pack> findOne(UUID id) {
        return tables.packs().find(tables.business(), id.toString()).onItem().ifNotNull().transform(PackDocument::toDomain);
    }

    @Override
    public Uni<Pack> save(Pack pack) {
        var d = PackDocument.of(tables.business(), pack);
        return tables.packs().put(tables.business(), d.id, d).replaceWith(pack);
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        return tables.packs().delete(tables.business(), id.toString());
    }
}
