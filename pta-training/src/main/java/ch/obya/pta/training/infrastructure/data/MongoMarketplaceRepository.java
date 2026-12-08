package ch.obya.pta.training.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.client.model.Filters;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.application.MarketplaceRepository;
import ch.obya.pta.training.application.PictureStore;
import ch.obya.pta.training.domain.Shared;
import ch.obya.pta.training.domain.Vocabulary;

/**
 * Exercises across businesses, in MongoDB: the one place that reads another business's library, and only what it
 * shares or what the current business uses of it.
 * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoMarketplaceRepository implements MarketplaceRepository {

    @Inject
    MongoPictureStore pictures;

    @Override
    public Uni<List<Shared>> shared(ExerciseRepository.Search search, String except) {
        var filter = Filters.and(MongoExerciseRepository.criteria(search), Filters.eq("visibility", Vocabulary.Visibility.SHARED.name()),
                Filters.ne(MongoTenantScope.FIELD, except));
        return MongoExerciseEntity.<MongoExerciseEntity>find(filter).list().map(MongoMarketplaceRepository::shared);
    }

    @Override
    public Uni<Shared> sharedOne(UUID id, String except) {
        return MongoExerciseEntity.<MongoExerciseEntity>find(Filters.and(Filters.eq("_id", id.toString()),
                        Filters.eq("visibility", Vocabulary.Visibility.SHARED.name()), Filters.ne(MongoTenantScope.FIELD, except)))
                .firstResult().onItem().ifNotNull().transform(d -> new Shared(d.toDomain(), d.tenantId));
    }

    @Override
    public Uni<List<Shared>> of(Collection<UUID> ids, ExerciseRepository.Search search) {
        if (ids.isEmpty()) return Uni.createFrom().item(List.of());
        return MongoExerciseEntity.<MongoExerciseEntity>find(Filters.and(MongoExerciseRepository.criteria(search),
                        Filters.in("_id", ids.stream().map(UUID::toString).toList())))
                .list().map(MongoMarketplaceRepository::shared);
    }

    @Override
    public Uni<List<Offered>> publishedPacks(String except) {
        return MongoPackEntity.<MongoPackEntity>find(Filters.and(Filters.eq("status", "PUBLISHED"), Filters.ne(MongoTenantScope.FIELD, except)),
                        com.mongodb.client.model.Sorts.descending("updatedAt")).list()
                .map(l -> l.stream().map(d -> new Offered(d.toDomain(), d.tenantId)).toList());
    }

    @Override
    public Uni<Offered> pack(UUID id) {
        return MongoPackEntity.<MongoPackEntity>find(Filters.eq("_id", id.toString())).firstResult()
                .onItem().ifNotNull().transform(d -> new Offered(d.toDomain(), d.tenantId));
    }

    @Override
    public Uni<PictureStore.Content> picture(String owner, UUID exercise, String name) {
        return pictures.getOf(owner, exercise, name);
    }

    private static List<Shared> shared(List<MongoExerciseEntity> documents) {
        var byId = new java.util.HashMap<UUID, String>();
        documents.forEach(d -> byId.put(UUID.fromString(d.id), d.tenantId));
        return MongoExerciseRepository.byName(documents.stream().map(MongoExerciseEntity::toDomain).toList()).stream()
                .map(e -> new Shared(e, byId.get(e.id()))).toList();
    }
}
