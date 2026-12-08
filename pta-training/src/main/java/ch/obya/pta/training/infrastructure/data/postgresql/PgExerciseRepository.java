package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Where;
import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Vocabulary;

/** The exercises in PostgreSQL, every statement scoped to the current business. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgExerciseRepository implements ExerciseRepository {

    @Inject
    TrainingTables tables;

    @Override
    public Uni<List<Exercise>> find(Search search) {
        return tables.exercises().list(tables.business(), criteria(search), null)
                .map(l -> byName(l.stream().map(ExerciseDocument::toDomain).toList()));
    }

    @Override
    public Uni<Exercise> findOne(UUID id) {
        return tables.exercises().find(tables.business(), id.toString()).onItem().ifNotNull().transform(ExerciseDocument::toDomain);
    }

    @Override
    public Uni<Exercise> save(Exercise exercise) {
        var d = ExerciseDocument.of(tables.business(), exercise);
        return tables.exercises().put(tables.business(), d.id, d).replaceWith(exercise);
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        return tables.exercises().delete(tables.business(), id.toString());
    }

    static List<Exercise> byName(List<Exercise> exercises) {
        return exercises.stream().sorted(Comparator.comparing((Exercise e) -> e.nameIn("en"), String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** The search as a condition, in any business. */
    static Where criteria(Search search) {
        var conditions = new ArrayList<Where>();
        if (search.text() != null && !search.text().isBlank()) {
            conditions.add(Where.of("exists (select 1 from jsonb_each_text(coalesce(data->'name', '{}'::jsonb)) n where n.value ilike ? escape '\\')",
                    "%" + search.text().strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"));
        }
        if (search.level() != null) {
            conditions.add(Where.of("data->>'level' = any(?)", (Object) Arrays.stream(Vocabulary.Level.values())
                    .filter(l -> l.ordinal() <= search.level().ordinal()).map(Enum::name).toArray(String[]::new)));
        }
        if (search.equipment() != null && !search.equipment().isEmpty()) {
            // nothing needed but this equipment
            conditions.add(Where.of("not exists (select 1 from jsonb_array_elements_text(coalesce(data->'equipment', '[]'::jsonb)) e where not (e.value = any(?)))",
                    (Object) search.equipment().stream().map(Enum::name).toArray(String[]::new)));
        }
        if (search.muscle() != null) conditions.add(Where.of("jsonb_exists(coalesce(data->'muscles', '[]'::jsonb), ?)", search.muscle().name()));
        if (search.goal() != null) conditions.add(Where.of("jsonb_exists(coalesce(data->'goals', '[]'::jsonb), ?)", search.goal().name()));
        if (search.visibility() != null) conditions.add(Where.of("data->>'visibility' = ?", search.visibility().name()));
        return Where.every(conditions);
    }
}
