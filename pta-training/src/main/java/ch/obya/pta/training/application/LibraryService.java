package ch.obya.pta.training.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Adoption;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Picture;
import ch.obya.pta.training.domain.Shared;

/**
 * A business's exercise library: its own exercises and their pictures, and the exercises other businesses share that it
 * uses as they are (theirs: read only, their changes reach it).
 */
@ApplicationScoped
public class LibraryService {

    static final String NOT_OURS = "This exercise is used as its owner shares it: copy it to change it.";

    /**
     * An exercise of the library.
     *
     * @param owner      the business whose it is, when another's used as it is; {@code null}: the library's own
     * @param copiedFrom the business it was copied from, for a copy
     */
    public record Entry(Exercise exercise, String owner, String copiedFrom) {
        public boolean own() {
            return owner == null;
        }
    }

    @Inject
    ExerciseRepository exercises;

    @Inject
    PictureStore pictures;

    @Inject
    AdoptionRepository adoptions;

    @Inject
    MarketplaceRepository marketplace;

    /** Its own exercises and those it uses (not when searching by visibility: the visibility is the owner's say), by name. */
    public Uni<List<Entry>> entries(ExerciseRepository.Search search) {
        return adoptions.all().flatMap(all -> {
            var copies = new java.util.HashMap<UUID, String>();
            var uses = new java.util.HashMap<UUID, String>();
            all.forEach(a -> (a.kind() == Adoption.Kind.COPY ? copies : uses).put(a.exercise(), a.owner()));
            var used = search.visibility() != null ? Uni.createFrom().item(List.<Shared>of()) : marketplace.of(uses.keySet(), search);
            return exercises.find(search).flatMap(own -> used.map(theirs -> {
                var entries = new ArrayList<Entry>();
                own.forEach(e -> entries.add(new Entry(e, null, copies.get(e.id()))));
                theirs.forEach(s -> entries.add(new Entry(s.exercise(), s.owner(), null)));
                entries.sort(java.util.Comparator.comparing((Entry e) -> e.exercise().nameIn("en"), String.CASE_INSENSITIVE_ORDER));
                return (List<Entry>) entries;
            }));
        });
    }

    /** Every exercise the library holds, its own and those it uses. */
    public Uni<List<Exercise>> exercises(ExerciseRepository.Search search) {
        return entries(search).map(l -> l.stream().map(Entry::exercise).toList());
    }

    public Uni<Entry> entry(UUID id) {
        return exercises.findOne(id).flatMap(own -> own != null
                ? adoptions.all().map(all -> new Entry(own, null, all.stream()
                        .filter(a -> a.kind() == Adoption.Kind.COPY && a.exercise().equals(id)).map(Adoption::owner).findFirst().orElse(null)))
                : used(id).flatMap(owner -> owner == null
                        ? Uni.createFrom().failure(new NotFoundException("No exercise " + id))
                        : marketplace.of(List.of(id), ExerciseRepository.Search.all()).map(l -> {
                            if (l.isEmpty()) throw new NotFoundException("No exercise " + id);
                            return new Entry(l.get(0).exercise(), owner, null);
                        })));
    }

    /** One of its own exercises; one it uses is not its to change. */
    public Uni<Exercise> one(UUID id) {
        return exercises.findOne(id).flatMap(own -> own != null ? Uni.createFrom().item(own)
                : used(id).map(owner -> {
                    if (owner != null) throw new IllegalArgumentException(NOT_OURS);
                    throw new NotFoundException("No exercise " + id);
                }));
    }

    /** The business whose exercise the library uses; {@code null}: none it uses. */
    private Uni<String> used(UUID id) {
        return adoptions.all().map(all -> all.stream().filter(a -> a.kind() == Adoption.Kind.USE && a.exercise().equals(id))
                .map(Adoption::owner).findFirst().orElse(null));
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

    /** Removes one of its own exercises and its pictures; for one it uses, stops using it. */
    public Uni<Void> remove(UUID id) {
        return exercises.remove(id).flatMap(removed -> {
            if (removed) return pictures.removeAll(id).flatMap(x -> adoptions.forget(id));
            return adoptions.removeUse(id).flatMap(stopped -> stopped ? Uni.createFrom().voidItem()
                    : Uni.createFrom().failure(new NotFoundException("No exercise " + id)));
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

    /** A picture of one of its exercises, its own or one it uses. */
    public Uni<PictureStore.Content> picture(UUID id, String name) {
        return pictures.get(id, name)
                .flatMap(own -> own != null ? Uni.createFrom().item(own)
                        : used(id).flatMap(owner -> owner == null ? Uni.createFrom().nullItem() : marketplace.picture(owner, id, name)))
                .onItem().ifNull().failWith(() -> new NotFoundException("No picture " + name));
    }

    public Uni<Void> removePicture(UUID id, String name) {
        return one(id).flatMap(exercise -> {
            var kept = exercise.pictures().stream().filter(p -> !p.name().equals(name)).toList();
            if (kept.size() == exercise.pictures().size()) return Uni.createFrom().failure(new NotFoundException("No picture " + name));
            return exercises.save(exercise.withPictures(kept)).flatMap(x -> pictures.remove(id, name));
        });
    }
}
