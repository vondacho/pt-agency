package ch.obya.pta.training.infrastructure.data;

import static ch.obya.pta.training.domain.Vocabulary.Contraindication.*;
import static ch.obya.pta.training.domain.Vocabulary.Equipment.*;
import static ch.obya.pta.training.domain.Vocabulary.Goal.*;
import static ch.obya.pta.training.domain.Vocabulary.Muscle.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.training.application.AnamnesisRepository;
import ch.obya.pta.training.application.ExerciseRepository;
import ch.obya.pta.training.application.PackRepository;
import ch.obya.pta.training.application.ProgramRepository;

import ch.obya.pta.training.domain.Anamnesis;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Pack;
import ch.obya.pta.training.domain.Program;
import ch.obya.pta.training.domain.Vocabulary;
import ch.obya.pta.training.domain.Vocabulary.Level;
import ch.obya.pta.training.domain.Vocabulary.Pattern;
import ch.obya.pta.training.domain.Vocabulary.Visibility;

/**
 * Development and test data only, written again at each start: the libraries of François Marques (strength and
 * personal training) and Luisa Castañeda (Zumba and conditioning), and the anamnesis of Luisa's client Camille, to
 * review, Luisa's template "Dance fit", Alice's programme at François', and a published pack each. Pictures are added through the API.
 */
@Singleton
@IfBuildProfile(anyOf = {"dev", "test"})
public class DevSeed {

    public static final String FRANCOIS = "francois-marques";
    public static final String LUISA = "luisa-castaneda";
    /** Luisa's client Camille Roux (pta-customer's), whose anamnesis is seeded, to review. */
    public static final UUID CAMILLE = UUID.fromString("21000000-0000-0000-0000-000000000001");
    /** François' client Alice Martin (pta-customer's), who follows {@link #ALICE_PROGRAM}. */
    public static final UUID ALICE = UUID.fromString("20000000-0000-0000-0000-00000000000a");
    public static final UUID ALICE_PROGRAM = UUID.fromString("72000000-0000-0000-0000-000000000001");
    /** Luisa's template "Dance fit, 4 weeks". */
    public static final UUID DANCE_FIT = UUID.fromString("72000000-0000-0000-0000-000000000011");
    /** François' pack "Strength basics" (EUR 29), Luisa's "Latin cardio" (CHF 19): published. */
    public static final UUID STRENGTH_PACK = UUID.fromString("73000000-0000-0000-0000-000000000001");
    public static final UUID LATIN_PACK = UUID.fromString("73000000-0000-0000-0000-000000000011");
    /** François' goblet squat, for the tests. */
    public static final UUID GOBLET_SQUAT = UUID.fromString("70000000-0000-0000-0000-000000000001");

    @Inject
    ExerciseRepository exercises;

    @Inject
    AnamnesisRepository anamneses;

    @Inject
    PackRepository packs;

    @Inject
    ProgramRepository programs;

    @Inject
    Tenants tenants;

    /** Written through the repositories: the same with either storage. */
    void onStart(@Observes StartupEvent event) {
        in(FRANCOIS, () -> each(francois(), exercises::save)).await().indefinitely();
        in(LUISA, () -> each(luisa(), exercises::save)).await().indefinitely();
        // Camille's anamnesis: submitted, a knee to take care of, to review
        var camille = new Anamnesis(CAMILLE, 1,
                Set.of(CARDIO, WEIGHT_LOSS), Level.BEGINNER, 2, 60, Set.of(MAT, BANDS), Set.of(KNEE),
                "Operated on the left knee (meniscus) in 2023; it hurts when I jump.",
                Map.of(Anamnesis.Question.BONE_OR_JOINT, true, Anamnesis.Question.HEART_OR_BLOOD_PRESSURE, false),
                null, "I'd like to dance without pain.", new Anamnesis.Consent(Instant.parse("2026-12-01T18:00:00Z"),
                Anamnesis.CONSENT_TEXT), Instant.parse("2026-12-01T18:00:00Z"), null);
        in(LUISA, () -> anamneses.erase(CAMILLE).flatMap(n -> anamneses.add(camille))).await().indefinitely();
        in(FRANCOIS, () -> packs.save(new Pack(STRENGTH_PACK, Map.of("en", "Strength basics", "fr", "Bases de la force", "pt", "Bases da força"),
                        Map.of("en", "Hip hinge and full-body strength, for clients who start lifting."), List.of(id(2), id(6)),
                        new java.math.BigDecimal("29.00"), "EUR", Pack.Status.PUBLISHED, Instant.parse("2026-12-01T10:00:00Z")))).await().indefinitely();
        in(LUISA, () -> packs.save(new Pack(LATIN_PACK, Map.of("fr", "Cardio latino", "en", "Latin cardio", "es", "Cardio latino"),
                        Map.of("fr", "Des pas de danse qui font monter le cardio.", "en", "Dance steps that raise the heart rate."), List.of(id(13)),
                        new java.math.BigDecimal("19.00"), "CHF", Pack.Status.PUBLISHED, Instant.parse("2026-12-01T10:00:00Z")))).await().indefinitely();
        in(FRANCOIS, () -> programs.save(aliceProgram())).await().indefinitely();
        in(LUISA, () -> programs.save(danceFit())).await().indefinitely();
    }

    private <T> Uni<T> in(String business, java.util.function.Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of(business), work);
    }

    private static <T> Uni<Void> each(List<T> items, java.util.function.Function<T, Uni<T>> save) {
        return Multi.createFrom().iterable(items).onItem().transformToUniAndConcatenate(save::apply).collect().last().replaceWithVoid();
    }

    static List<Exercise> francois() {
        var coach = "francois";
        return List.of(
                exercise(1, "Goblet squat", "Squat goblet", "Squat holding a dumbbell against the chest.",
                        "Feet shoulder-width apart\nHold the weight against the chest, elbows down\nSit back and down, chest up\nPush through the heels to stand",
                        "https://www.youtube.com/watch?v=MeIiIdhvXT4", Level.BEGINNER, Set.of(QUADRICEPS, GLUTES, CORE),
                        Set.of(Pattern.SQUAT), Set.of(DUMBBELLS), Set.of(STRENGTH, HYPERTROPHY), Set.of(KNEE),
                        Visibility.SHARED, coach),
                exercise(2, "Romanian deadlift", "Soulevé de terre roumain", "Hip hinge with a barbell, knees softly bent.",
                        "Hold the bar at hip height\nPush the hips back, bar close to the legs\nStop when the back would round\nDrive the hips forward to stand",
                        null, Level.INTERMEDIATE, Set.of(HAMSTRINGS, GLUTES, BACK), Set.of(Pattern.HINGE), Set.of(BARBELL),
                        Set.of(STRENGTH), Set.of(LOWER_BACK), Visibility.FOR_SALE, coach),
                exercise(3, "Push-up", "Pompe", "The classic: body in a line, chest to the floor.",
                        "Hands under the shoulders\nBody in a straight line\nLower the chest to the floor\nPush back up",
                        null, Level.BEGINNER, Set.of(CHEST, ARMS, CORE), Set.of(Pattern.PUSH), Set.of(NONE),
                        Set.of(STRENGTH, ENDURANCE), Set.of(WRIST, SHOULDER), Visibility.SHARED, coach),
                exercise(4, "Pull-up", "Traction", "Pull the body up to the bar, chin over it.",
                        "Hang with straight arms, hands shoulder-width\nPull the chest to the bar\nLower slowly",
                        null, Level.ADVANCED, Set.of(BACK, ARMS), Set.of(Pattern.PULL), Set.of(PULL_UP_BAR),
                        Set.of(STRENGTH), Set.of(SHOULDER), Visibility.PRIVATE, coach),
                exercise(5, "Plank", "Gainage", "Hold the body in a line on the forearms.",
                        "Forearms under the shoulders\nBody in a straight line, glutes tight\nBreathe and hold",
                        null, Level.BEGINNER, Set.of(CORE), Set.of(Pattern.ISOMETRIC), Set.of(MAT),
                        Set.of(STRENGTH, BALANCE), Set.of(PREGNANCY), Visibility.PRIVATE, coach),
                exercise(6, "Farmer's carry", "Marche du fermier", "Walk tall with a heavy weight in each hand.",
                        "Pick up the weights with a flat back\nWalk with short steps, shoulders down\nPut them down with a flat back",
                        null, Level.INTERMEDIATE, Set.of(FULL_BODY, CORE), Set.of(Pattern.CARRY), Set.of(DUMBBELLS),
                        Set.of(STRENGTH, ENDURANCE), Set.of(LOWER_BACK, HYPERTENSION), Visibility.FOR_SALE, coach));
    }

    static List<Exercise> luisa() {
        var coach = "luisa";
        return List.of(
                exercise(11, "Salsa basic step", "Pas de base salsa", "The salsa basic, forward and back, to the beat.",
                        "Step forward with the left foot on 1\nShift weight on 2 and 3\nStep back with the right on 5, shift on 6 and 7",
                        "https://vimeo.com/76979871", Level.BEGINNER, Set.of(FULL_BODY), Set.of(Pattern.DANCE), Set.of(NONE),
                        Set.of(CARDIO, COORDINATION), Set.of(), Visibility.SHARED, coach),
                exercise(12, "Cumbia march", "Marche cumbia", "A marching step with the cumbia's arm swing.",
                        "March in place\nSwing the arms in opposition\nAdd a turn every eight counts",
                        null, Level.BEGINNER, Set.of(FULL_BODY, CALVES), Set.of(Pattern.DANCE, Pattern.LOCOMOTION),
                        Set.of(NONE), Set.of(CARDIO, COORDINATION, WEIGHT_LOSS), Set.of(ANKLE), Visibility.PRIVATE, coach),
                exercise(13, "Reggaeton squat jump", "Squat sauté reggaeton", "A squat into a jump, on the beat.",
                        "Squat on 1 and 2\nJump on 3\nLand softly on 4",
                        null, Level.INTERMEDIATE, Set.of(QUADRICEPS, GLUTES, CALVES), Set.of(Pattern.SQUAT, Pattern.DANCE),
                        Set.of(NONE), Set.of(CARDIO, WEIGHT_LOSS), Set.of(KNEE, ANKLE, PREGNANCY, HEART), Visibility.FOR_SALE, coach),
                exercise(14, "Hip circles", "Cercles de hanches", "Large hip circles to warm up and mobilise.",
                        "Feet hip-width apart, hands on the hips\nDraw large circles, eight each way",
                        null, Level.BEGINNER, Set.of(CORE, GLUTES), Set.of(Pattern.ROTATION), Set.of(NONE),
                        Set.of(MOBILITY), Set.of(), Visibility.PRIVATE, coach),
                exercise(15, "Resistance band row", "Tirage à l'élastique", "Row a band anchored at chest height.",
                        "Anchor the band at chest height\nPull the elbows back, squeeze the shoulder blades\nReturn slowly",
                        null, Level.BEGINNER, Set.of(BACK, ARMS), Set.of(Pattern.PULL), Set.of(BANDS),
                        Set.of(STRENGTH, REHAB), Set.of(), Visibility.PRIVATE, coach));
    }

    static Program aliceProgram() {
        return new Program(ALICE_PROGRAM, ALICE, "Strong back, 6 weeks", "Two sessions a week. Add 1 kg to the squat when all sets feel easy.",
                6, java.time.LocalDate.of(2026, 12, 1), Program.Status.ASSIGNED, List.of(
                new Program.Session("A — legs and core", "Warm up 10 minutes first.", List.of(
                        new Program.Block(GOBLET_SQUAT, 3, 10, null, "12 kg", "3-1-1", 90, "Heels down, chest up."),
                        new Program.Block(id(5), 3, null, 30, null, null, 60, null))),
                new Program.Session("B — upper body", null, List.of(
                        new Program.Block(id(3), 3, 8, null, "body weight", null, 90, "On the knees if needed."),
                        new Program.Block(id(5), 2, null, 40, null, null, 60, null)))),
                "francois", Instant.parse("2026-12-01T10:00:00Z"));
    }

    static Program danceFit() {
        return new Program(DANCE_FIT, null, "Dance fit, 4 weeks", "Three short sessions a week, to the music.", 4, null,
                Program.Status.DRAFT, List.of(new Program.Session("Warm up and steps", null, List.of(
                        new Program.Block(id(14), 2, null, 60, null, null, 30, null),
                        new Program.Block(id(11), 4, null, 120, null, null, 30, null),
                        new Program.Block(id(12), 4, null, 120, null, null, 30, null)))),
                "luisa", Instant.parse("2026-12-01T10:00:00Z"));
    }

    private static UUID id(int n) {
        return UUID.fromString("70000000-0000-0000-0000-%012d".formatted(n));
    }

    private static Exercise exercise(int n, String en, String fr, String description, String steps, String video,
                                     Level level, Set<Vocabulary.Muscle> muscles, Set<Pattern> patterns,
                                     Set<Vocabulary.Equipment> equipment, Set<Vocabulary.Goal> goals,
                                     Set<Vocabulary.Contraindication> contraindications, Visibility visibility, String author) {
        return new Exercise(UUID.fromString("70000000-0000-0000-0000-%012d".formatted(n)), Map.of("en", en, "fr", fr),
                Map.of("en", description), Map.of("en", steps), video, level, muscles, patterns, equipment, goals,
                contraindications, visibility, author, List.of(), Instant.parse("2026-01-01T00:00:00Z"));
    }
}
