package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Where;
import ch.obya.pta.training.application.AdoptionRepository;
import ch.obya.pta.training.domain.Adoption;

/** What the business took from others' libraries, in PostgreSQL. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgAdoptionRepository implements AdoptionRepository {

    @Inject
    TrainingTables tables;

    @Override
    public Uni<List<Adoption>> all() {
        return tables.adoptions().list(tables.business(), Where.all(), null).map(l -> l.stream().map(AdoptionDocument::toDomain).toList());
    }

    @Override
    public Uni<Adoption> add(Adoption adoption) {
        var d = AdoptionDocument.of(tables.business(), adoption);
        return tables.adoptions().put(tables.business(), d.id, d).replaceWith(adoption);
    }

    @Override
    public Uni<Boolean> removeUse(UUID exercise) {
        return tables.adoptions().deleteWhere(tables.business(), Where.of("data->>'exercise' = ?", exercise.toString())
                .and(Where.of("data->>'kind' = ?", Adoption.Kind.USE.name()))).map(n -> n > 0);
    }

    @Override
    public Uni<Void> forget(UUID exercise) {
        return tables.adoptions().deleteWhere(tables.business(), Where.of("data->>'exercise' = ?", exercise.toString())).replaceWithVoid();
    }
}
