package ch.obya.pta.training.application;

import java.util.List;
import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Vocabulary;

/** The current business's exercises. */
public interface ExerciseRepository {

    /**
     * What the library is searched by; any absent criterion keeps every exercise.
     *
     * @param text      in its name, in any language
     * @param level     at most this level (an exercise for beginners suits an advanced client)
     * @param equipment only exercises needing nothing but this equipment
     */
    record Search(String text, Vocabulary.Level level, java.util.Set<Vocabulary.Equipment> equipment,
                  Vocabulary.Muscle muscle, Vocabulary.Goal goal, Vocabulary.Visibility visibility) {
        public static Search all() {
            return new Search(null, null, null, null, null, null);
        }
    }

    Uni<List<Exercise>> find(Search search);

    /** {@code null} when unknown in this business. */
    Uni<Exercise> findOne(UUID id);

    Uni<Exercise> save(Exercise exercise);

    /** Whether there was one to remove. */
    Uni<Boolean> remove(UUID id);
}
