package ch.obya.pta.training.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Program;

/**
 * A business's training programmes: built by its coaches from its library, assigned to clients (who then see them),
 * or kept as templates to copy for a client.
 */
@ApplicationScoped
public class ProgramService {

    /** A programme with the exercises it names, as the library has them now (a removed one is absent). */
    public record Detailed(Program program, Map<UUID, Exercise> exercises) {
    }

    @Inject
    ProgramRepository programs;

    @Inject
    LibraryService library;

    public Uni<List<Program>> find(UUID customer, boolean templates, Program.Status status) {
        return programs.find(customer, templates, status);
    }

    public Uni<Program> one(UUID id) {
        return programs.findOne(id).onItem().ifNull().failWith(() -> new NotFoundException("No programme " + id));
    }

    public Uni<Detailed> detailed(UUID id) {
        return one(id).flatMap(this::detailed);
    }

    /** The client's programmes to follow, with their exercises. */
    public Uni<List<Detailed>> followedBy(UUID customer) {
        return programs.find(customer, false, Program.Status.ASSIGNED).flatMap(list -> list.isEmpty()
                ? Uni.createFrom().item(List.<Detailed>of())
                : Uni.join().all(list.stream().map(this::detailed).toList()).andFailFast());
    }

    /** A new programme, by the coach {@code author}: a draft, or assigned to its client at once. */
    public Uni<Program> create(Program draft, String author) {
        var program = new Program(UUID.randomUUID(), draft.customer(), draft.title(), draft.notes(), draft.weeks(),
                draft.start(), draft.status(), draft.sessions(), author, Instant.now());
        return known(program, List.of()).flatMap(programs::save);
    }

    /**
     * Changes it; its client and author stay. Assigning it is changing its status. An exercise it named already may be
     * gone from the library since; one added is of the library.
     */
    public Uni<Program> change(UUID id, Program changes) {
        return one(id).flatMap(current -> known(new Program(id, current.customer(), changes.title(), changes.notes(),
                changes.weeks(), changes.start(), changes.status(), changes.sessions(), current.author(), Instant.now()), current.exercises()))
                .flatMap(programs::save);
    }

    /** A draft for the client, copied from a programme (a template, or another client's). */
    public Uni<Program> copy(UUID id, UUID customer, String author) {
        return one(id).flatMap(source -> programs.save(new Program(UUID.randomUUID(), customer, source.title(),
                source.notes(), source.weeks(), customer == null ? null : LocalDate.now(), Program.Status.DRAFT,
                source.sessions(), author, Instant.now())));
    }

    /**
     * The customer's own copy of a template they bought (pta-invoicing, once paid), assigned to them from today: they
     * follow it on the site, their coach may adapt it. The same order again: the same copy. Refused for good when none of
     * its exercises is left: the payment is given back.
     */
    public Uni<Program> sold(UUID template, UUID customer, UUID order) {
        if (customer == null || order == null) return Uni.createFrom().failure(new IllegalArgumentException("A programme sold names its customer and order."));
        var id = UUID.nameUUIDFromBytes(("sold:" + order).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return programs.findOne(id).flatMap(existing -> existing != null ? Uni.createFrom().item(existing)
                : one(template).flatMap(source -> {
                    if (!source.template()) return Uni.createFrom().failure(new NotFoundException("No template " + template));
                    return detailed(source).flatMap(d -> {
                        if (d.exercises().isEmpty()) return Uni.createFrom().failure(new Refused(Refused.Reason.NOTHING_LEFT, "None of this programme's exercises is left."));
                        return programs.save(new Program(id, customer, source.title(), source.notes(), source.weeks(),
                                LocalDate.now(), Program.Status.ASSIGNED, source.sessions(), source.author(), Instant.now()));
                    });
                }));
    }

    public Uni<Void> remove(UUID id) {
        return programs.remove(id).flatMap(removed -> removed ? Uni.createFrom().voidItem()
                : Uni.createFrom().failure(new NotFoundException("No programme " + id)));
    }

    /** Refuses exercises the business's library does not have (its own, or one it uses), but those {@code before}. */
    private Uni<Program> known(Program program, List<UUID> before) {
        if (program.exercises().isEmpty()) return Uni.createFrom().item(program);
        return library.exercises(ExerciseRepository.Search.all()).map(all -> {
            var ids = all.stream().map(Exercise::id).collect(Collectors.toSet());
            var unknown = program.exercises().stream().filter(e -> !ids.contains(e) && !before.contains(e)).toList();
            if (!unknown.isEmpty()) throw new IllegalArgumentException("Not exercises of the library: " + unknown);
            return program;
        });
    }

    private Uni<Detailed> detailed(Program program) {
        if (program.exercises().isEmpty()) return Uni.createFrom().item(new Detailed(program, Map.of()));
        return library.exercises(ExerciseRepository.Search.all()).map(all -> new Detailed(program, all.stream()
                .filter(e -> program.exercises().contains(e.id()))
                .collect(Collectors.toMap(Exercise::id, Function.identity()))));
    }
}
