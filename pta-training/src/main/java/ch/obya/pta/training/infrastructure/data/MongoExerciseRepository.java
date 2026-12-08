package ch.obya.pta.training.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.Document;
import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Vocabulary;

/** The exercises in MongoDB, every query scoped to the current business. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoExerciseRepository implements ExerciseRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Exercise>> find(Search search) {
        return MongoExerciseEntity.<MongoExerciseEntity>find(tenant.filter(criteria(search)), Sorts.ascending("updatedAt")).list()
                .map(list -> byName(list.stream().map(MongoExerciseEntity::toDomain).toList()));
    }

    static List<Exercise> byName(List<Exercise> exercises) {
        return exercises.stream()
                .sorted(java.util.Comparator.comparing((Exercise e) -> e.nameIn("en"), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** The search as a filter, in any business. */
    static Bson criteria(Search search) {
        var filters = new ArrayList<Bson>();
        if (search.text() != null && !search.text().isBlank()) {
            var text = Pattern.compile(Pattern.quote(search.text().strip()), Pattern.CASE_INSENSITIVE);
            filters.add(Filters.or(Vocabulary.LANGUAGES.stream().map(l -> Filters.regex("name." + l, text)).toList()));
        }
        if (search.level() != null) {
            filters.add(Filters.in("level", Arrays.stream(Vocabulary.Level.values())
                    .filter(l -> l.ordinal() <= search.level().ordinal()).map(Enum::name).toList()));
        }
        if (search.equipment() != null && !search.equipment().isEmpty()) {
            // nothing needed but this equipment
            filters.add(new Document("equipment", new Document("$not", new Document("$elemMatch",
                    new Document("$nin", search.equipment().stream().map(Enum::name).toList())))));
        }
        if (search.muscle() != null) filters.add(Filters.eq("muscles", search.muscle().name()));
        if (search.goal() != null) filters.add(Filters.eq("goals", search.goal().name()));
        if (search.visibility() != null) filters.add(Filters.eq("visibility", search.visibility().name()));
        return filters.isEmpty() ? Filters.empty() : Filters.and(filters);
    }

    @Override
    public Uni<Exercise> findOne(UUID id) {
        return MongoExerciseEntity.<MongoExerciseEntity>find(tenant.byId(id.toString())).firstResult()
                .onItem().ifNotNull().transform(MongoExerciseEntity::toDomain);
    }

    @Override
    public Uni<Exercise> save(Exercise exercise) {
        var document = MongoExerciseEntity.of(tenant.id(), exercise);
        return MongoExerciseEntity.mongoCollection()
                .replaceOne(tenant.byId(document.id), document, new ReplaceOptions().upsert(true))
                .replaceWith(exercise);
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        return MongoExerciseEntity.delete(tenant.byId(id.toString())).map(n -> n > 0);
    }
}
