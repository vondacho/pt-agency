package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;
import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.application.MarketplaceRepository;
import ch.obya.pta.training.application.PictureStore;
import ch.obya.pta.training.domain.Shared;
import ch.obya.pta.training.domain.Vocabulary;

/**
 * Exercises across businesses, in PostgreSQL: the one place that reads another business's library, and only what it
 * shares or what the current business uses of it.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgMarketplaceRepository implements MarketplaceRepository {

    @Inject
    TrainingTables tables;

    @Inject
    PgPictureStore pictures;

    private static Where shared(String except) {
        return Where.of("data->>'visibility' = ?", Vocabulary.Visibility.SHARED.name()).and(Where.of("tenant_id <> ?", except));
    }

    @Override
    public Uni<List<Shared>> shared(ExerciseRepository.Search search, String except) {
        return tables.exercises().acrossBusinesses(PgExerciseRepository.criteria(search).and(shared(except)), null)
                .map(PgMarketplaceRepository::shared);
    }

    @Override
    public Uni<Shared> sharedOne(UUID id, String except) {
        return tables.exercises().acrossBusinesses(Where.of("id = ?", id.toString()).and(shared(except)), null)
                .map(l -> l.isEmpty() ? null : new Shared(l.get(0).document().data().toDomain(), l.get(0).tenant()));
    }

    @Override
    public Uni<List<Shared>> of(Collection<UUID> ids, ExerciseRepository.Search search) {
        if (ids.isEmpty()) return Uni.createFrom().item(List.of());
        return tables.exercises().acrossBusinesses(PgExerciseRepository.criteria(search)
                        .and(Where.of("id = any(?)", (Object) ids.stream().map(UUID::toString).toArray(String[]::new))), null)
                .map(PgMarketplaceRepository::shared);
    }

    @Override
    public Uni<List<Offered>> publishedPacks(String except) {
        return tables.packs().acrossBusinesses(Where.of("data->>'status' = 'PUBLISHED'").and(Where.of("tenant_id <> ?", except)),
                        "(data->>'updatedAt')::timestamptz desc")
                .map(l -> l.stream().map(o -> new Offered(o.document().data().toDomain(), o.tenant())).toList());
    }

    @Override
    public Uni<Offered> pack(UUID id) {
        return tables.packs().acrossBusinesses(Where.of("id = ?", id.toString()), null)
                .map(l -> l.isEmpty() ? null : new Offered(l.get(0).document().data().toDomain(), l.get(0).tenant()));
    }

    @Override
    public Uni<PictureStore.Content> picture(String owner, UUID exercise, String name) {
        return pictures.getOf(owner, exercise, name);
    }

    private static List<Shared> shared(List<Documents.Owned<ExerciseDocument>> documents) {
        var owners = new HashMap<UUID, String>();
        documents.forEach(o -> owners.put(UUID.fromString(o.document().id()), o.tenant()));
        return PgExerciseRepository.byName(documents.stream().map(o -> o.document().data().toDomain()).toList()).stream()
                .map(e -> new Shared(e, owners.get(e.id()))).toList();
    }
}
