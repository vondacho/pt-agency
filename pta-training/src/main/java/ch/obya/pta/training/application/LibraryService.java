package ch.obya.pta.training.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Picture;

/** A business's exercise library: its exercises and their pictures. */
@ApplicationScoped
public class LibraryService {

    @Inject
    ExerciseRepository exercises;

    @Inject
    PictureStore pictures;

    public Uni<List<Exercise>> find(ExerciseRepository.Search search) {
        return exercises.find(search);
    }

    public Uni<Exercise> one(UUID id) {
        return exercises.findOne(id).onItem().ifNull().failWith(() -> new NotFoundException("No exercise " + id));
    }

    /** A new exercise, by the coach {@code author}. */
    public Uni<Exercise> create(Exercise draft, String author) {
        var exercise = new Exercise(UUID.randomUUID(), draft.name(), draft.description(), draft.instructions(),
                draft.videoUrl(), draft.level(), draft.muscles(), draft.patterns(), draft.equipment(), draft.goals(),
                draft.contraindications(), draft.visibility(), author, List.of(), Instant.now());
        return exercises.save(exercise);
    }

    /** Changes what the exercise says; its author and pictures stay. */
    public Uni<Exercise> change(UUID id, Exercise changes) {
        return one(id).flatMap(current -> exercises.save(new Exercise(id, changes.name(), changes.description(),
                changes.instructions(), changes.videoUrl(), changes.level(), changes.muscles(), changes.patterns(),
                changes.equipment(), changes.goals(), changes.contraindications(), changes.visibility(),
                current.author(), current.pictures(), Instant.now())));
    }

    public Uni<Void> remove(UUID id) {
        return exercises.remove(id).flatMap(removed -> {
            if (!removed) return Uni.createFrom().failure(new NotFoundException("No exercise " + id));
            return pictures.removeAll(id);
        });
    }

    /** Adds a picture to the exercise (at most {@value Picture#MAX_COUNT}). */
    public Uni<Picture> addPicture(UUID id, String contentType, byte[] bytes) {
        return one(id).flatMap(exercise -> {
            if (exercise.pictures().size() >= Picture.MAX_COUNT) {
                return Uni.createFrom().failure(new IllegalArgumentException("At most 6 pictures per exercise."));
            }
            var picture = Picture.of(UUID.randomUUID() + "." + Picture.extensionOf(contentType).orElse("bin"), contentType, bytes);
            var all = new ArrayList<>(exercise.pictures());
            all.add(picture);
            return pictures.put(id, picture, bytes).flatMap(x -> exercises.save(exercise.withPictures(all))).replaceWith(picture);
        });
    }

    public Uni<PictureStore.Content> picture(UUID id, String name) {
        return pictures.get(id, name).onItem().ifNull().failWith(() -> new NotFoundException("No picture " + name));
    }

    public Uni<Void> removePicture(UUID id, String name) {
        return one(id).flatMap(exercise -> {
            var kept = exercise.pictures().stream().filter(p -> !p.name().equals(name)).toList();
            if (kept.size() == exercise.pictures().size()) return Uni.createFrom().failure(new NotFoundException("No picture " + name));
            return exercises.save(exercise.withPictures(kept)).flatMap(x -> pictures.remove(id, name));
        });
    }
}
