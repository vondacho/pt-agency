package ch.obya.pta.training.application;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.training.domain.Adoption;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Picture;
import ch.obya.pta.training.domain.Vocabulary;

/**
 * The exercises other businesses share, for the current business: to use as they are (theirs, their changes reach
 * it), or to copy as its own (crediting their source). A business's own shared exercises are not offered to it.
 */
@ApplicationScoped
public class MarketplaceService {

    /**
     * A shared exercise, offered to the current business.
     *
     * @param used   whether its library uses it
     * @param copied whether its library holds a copy of it
     */
    public record Offer(Exercise exercise, String owner, boolean used, boolean copied) {
    }

    @Inject
    TenantContext tenant;

    @Inject
    MarketplaceRepository marketplace;

    @Inject
    AdoptionRepository adoptions;

    @Inject
    ExerciseRepository exercises;

    @Inject
    PictureStore pictures;

    @Inject
    LibraryService library;

    public Uni<List<Offer>> offers(ExerciseRepository.Search search) {
        return adoptions.all().flatMap(all -> marketplace.shared(search, here()).map(shared -> shared.stream()
                .map(s -> new Offer(s.exercise(), s.owner(),
                        all.stream().anyMatch(a -> a.kind() == Adoption.Kind.USE && a.source().equals(s.exercise().id())),
                        all.stream().anyMatch(a -> a.kind() == Adoption.Kind.COPY && a.source().equals(s.exercise().id()))))
                .toList()));
    }

    /** Uses the shared exercise as it is: in the library, read only. */
    public Uni<LibraryService.Entry> use(UUID id) {
        return shared(id).flatMap(s -> adoptions.add(new Adoption(id, s.owner(), Adoption.Kind.USE, id, Instant.now()))
                .replaceWith(new LibraryService.Entry(s.exercise(), s.owner(), null)));
    }

    /** Copies the shared exercise, pictures included, as the library's own (private), by the coach {@code author}. */
    public Uni<LibraryService.Entry> copy(UUID id, String author) {
        return shared(id).flatMap(s -> {
            var source = s.exercise();
            var copy = UUID.randomUUID();
            var copied = new ArrayList<Picture>();
            return Multi.createFrom().iterable(source.pictures())
                    .onItem().transformToUniAndConcatenate(p -> marketplace.picture(s.owner(), source.id(), p.name())
                            .flatMap(c -> c == null ? Uni.createFrom().voidItem()
                                    : pictures.put(copy, c.picture(), c.bytes()).invoke(() -> copied.add(c.picture()))))
                    .collect().asList()
                    .flatMap(x -> exercises.save(new Exercise(copy, source.name(), source.description(), source.instructions(),
                            source.videoUrl(), source.level(), source.muscles(), source.patterns(), source.equipment(),
                            source.goals(), source.contraindications(), Vocabulary.Visibility.PRIVATE, author, copied, Instant.now())))
                    .flatMap(saved -> adoptions.add(new Adoption(copy, s.owner(), Adoption.Kind.COPY, source.id(), Instant.now()))
                            .replaceWith(new LibraryService.Entry(saved, null, s.owner())));
        });
    }

    /** A picture of a shared exercise, to see it before using it. */
    public Uni<PictureStore.Content> picture(UUID id, String name) {
        return shared(id).flatMap(s -> marketplace.picture(s.owner(), id, name))
                .onItem().ifNull().failWith(() -> new NotFoundException("No picture " + name));
    }

    private Uni<ch.obya.pta.training.domain.Shared> shared(UUID id) {
        return marketplace.sharedOne(id, here()).onItem().ifNull().failWith(() -> new NotFoundException("No shared exercise " + id));
    }

    private String here() {
        return tenant.current().value();
    }
}
