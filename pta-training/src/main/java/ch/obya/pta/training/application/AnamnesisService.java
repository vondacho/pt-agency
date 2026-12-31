package ch.obya.pta.training.application;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Anamnesis;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Matching;
import ch.obya.pta.training.domain.Vocabulary;

/**
 * Clients' training profiles: the client submits theirs (with their consent), a coach reviews it, completing it; each
 * is a new version. Erased on request.
 */
@ApplicationScoped
public class AnamnesisService {

    /** An exercise of the library and how it fits the client. */
    public record Fitting(Exercise exercise, Matching.Fit fit) {
    }

    /**
     * What a coach completes: an absent value ({@code null}) keeps the current one; an empty text clears it.
     */
    public record Completion(Set<Vocabulary.Goal> goals, Vocabulary.Level level, Integer sessionsPerWeek,
                             Integer minutesPerSession, Set<Vocabulary.Equipment> equipment,
                             Set<Vocabulary.Contraindication> conditions, String injuries, String medications,
                             String notes) {
    }

    /** The profile a coach read: its version, and when the client sent it (versions start again once erased). */
    public record Read(int version, Instant submittedAt) {
        boolean is(Anamnesis a) {
            return version == a.version() && submittedAt != null
                    && submittedAt.truncatedTo(ChronoUnit.MILLIS).equals(a.submittedAt().truncatedTo(ChronoUnit.MILLIS));
        }
    }

    /** How many times a profile sent at the same moment as another is tried again. */
    private static final int ATTEMPTS = 5;

    @Inject
    AnamnesisRepository anamneses;

    @Inject
    ProgramRepository programs;

    @Inject
    LibraryService library;

    public Uni<Anamnesis> current(UUID customer) {
        return anamneses.current(customer).onItem().ifNull().failWith(() -> new NotFoundException("No anamnesis for " + customer));
    }

    public Uni<List<Anamnesis>> history(UUID customer) {
        return anamneses.history(customer);
    }

    public Uni<List<Anamnesis>> toReview() {
        return anamneses.toReview();
    }

    /**
     * The client's answers, a new version to review. Consent is required: given now (when {@code consented}) or kept from
     * the previous version when given to the same wording. Sent twice at the same moment: one version after the other.
     */
    public Uni<Anamnesis> submit(UUID customer, Anamnesis answers, boolean consented) {
        return Uni.createFrom().deferred(() -> submitted(customer, answers, consented))
                .onFailure(AnamnesisRepository.VersionTaken.class).retry().atMost(ATTEMPTS);
    }

    private Uni<Anamnesis> submitted(UUID customer, Anamnesis answers, boolean consented) {
        return anamneses.current(customer).flatMap(previous -> {
            Anamnesis.Consent consent;
            if (consented) consent = new Anamnesis.Consent(Instant.now(), Anamnesis.CONSENT_TEXT);
            else if (previous != null && Anamnesis.CONSENT_TEXT.equals(previous.consent().text())) consent = previous.consent();
            else return Uni.createFrom().failure(new IllegalArgumentException("The consent to the processing of health data is required."));
            return anamneses.add(new Anamnesis(customer, next(previous), answers.goals(), answers.level(),
                    answers.sessionsPerWeek(), answers.minutesPerSession(), answers.equipment(), answers.conditions(),
                    answers.injuries(), answers.screening(), answers.medications(), answers.notes(), consent,
                    Instant.now(), null));
        });
    }

    /**
     * A coach's review of the current version: the profile as they complete it, and their notes; a new version, reviewed.
     * The client's consent and screening stay theirs.
     *
     * @param read the profile the coach read: refused when it is no longer the current one; {@code null}: not checked
     */
    public Uni<Anamnesis> review(UUID customer, Completion c, String coach, String notes, Read read) {
        return current(customer).invoke(p -> {
            if (read != null && !read.is(p)) throw changed();
        }).flatMap(p -> anamneses.add(new Anamnesis(customer, next(p),
                or(c.goals(), p.goals()), or(c.level(), p.level()), or(c.sessionsPerWeek(), p.sessionsPerWeek()),
                or(c.minutesPerSession(), p.minutesPerSession()), or(c.equipment(), p.equipment()),
                or(c.conditions(), p.conditions()), or(c.injuries(), p.injuries()), p.screening(),
                or(c.medications(), p.medications()), or(c.notes(), p.notes()), p.consent(), p.submittedAt(),
                new Anamnesis.Review(coach, Instant.now(), notes == null || notes.isBlank() ? null : notes.strip()))))
                .onFailure(AnamnesisRepository.VersionTaken.class).transform(f -> changed());
    }

    private static Refused changed() {
        return new Refused(Refused.Reason.PROFILE_CHANGED, "This profile changed since you opened it: read the new one, then review it.");
    }

    private static <T> T or(T value, T current) {
        return value != null ? value : current;
    }

    /**
     * The customer's account was closed: erases what they sent until then; what they sent since, their account open again,
     * stays. Asked again, it finds nothing more.
     */
    public Uni<Void> close(UUID customer, Instant before) {
        return anamneses.eraseSentBefore(customer, before).replaceWithVoid();
    }

    /**
     * The customer's account is closed for long: erases what is left of them here, their programmes, whose titles and notes
     * may name them. Asked again, it finds nothing more.
     */
    public Uni<Void> forget(UUID customer) {
        return programs.eraseOf(customer).chain(() -> anamneses.erase(customer)).replaceWithVoid();
    }

    /** Erases the customer's anamnesis, every version (their consent withdrawn). */
    public Uni<Void> erase(UUID customer) {
        return anamneses.erase(customer).replaceWithVoid();
    }

    /** The library as it fits the client: suitable exercises first. */
    public Uni<List<Fitting>> fittings(UUID customer) {
        return current(customer).flatMap(a -> library.exercises(ExerciseRepository.Search.all()).map(list -> list.stream()
                .map(e -> new Fitting(e, Matching.of(e, a)))
                .sorted(java.util.Comparator.comparing((Fitting f) -> !f.fit().suitable()))
                .toList()));
    }

    private static int next(Anamnesis previous) {
        return previous == null ? 1 : previous.version() + 1;
    }
}
