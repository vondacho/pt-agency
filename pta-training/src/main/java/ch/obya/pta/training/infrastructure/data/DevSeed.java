package ch.obya.pta.training.infrastructure.data;

import static ch.obya.pta.training.domain.Vocabulary.Contraindication.*;
import static ch.obya.pta.training.domain.Vocabulary.Equipment.*;
import static ch.obya.pta.training.domain.Vocabulary.Goal.*;
import static ch.obya.pta.training.domain.Vocabulary.Muscle.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

import com.mongodb.client.model.Filters;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.runtime.StartupEvent;

import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Vocabulary;
import ch.obya.pta.training.domain.Vocabulary.Level;
import ch.obya.pta.training.domain.Vocabulary.Pattern;
import ch.obya.pta.training.domain.Vocabulary.Visibility;

/**
 * Development and test data only, written again at each start: the libraries of François Marques (strength and
 * personal training) and Luisa Castañeda (Zumba and conditioning). Their pictures are added through the API.
 */
@Singleton
@IfBuildProfile(anyOf = {"dev", "test"})
public class DevSeed {

    public static final String FRANCOIS = "francois-marques";
    public static final String LUISA = "luisa-castaneda";
    /** François' goblet squat, for the tests. */
    public static final UUID GOBLET_SQUAT = UUID.fromString("70000000-0000-0000-0000-000000000001");

    void onStart(@Observes StartupEvent event) {
        var all = new ArrayList<MongoExerciseEntity>();
        francois().forEach(e -> all.add(MongoExerciseEntity.of(FRANCOIS, e)));
        luisa().forEach(e -> all.add(MongoExerciseEntity.of(LUISA, e)));
        MongoExerciseEntity.delete(Filters.in("_id", all.stream().map(e -> e.id).toList()))
                .flatMap(deleted -> MongoExerciseEntity.persist(all))
                .await().indefinitely();
    }

    static List<Exercise> francois() {
        var coach = "francois";
        return List.of(
                exercise(1, "Goblet squat", "Squat goblet", "Squat holding a kettlebell or dumbbell against the chest.",
                        "Feet shoulder-width apart\nHold the weight against the chest, elbows down\nSit back and down, chest up\nPush through the heels to stand",
                        "https://www.youtube.com/watch?v=MeIiIdhvXT4", Level.BEGINNER, Set.of(QUADRICEPS, GLUTES, CORE),
                        Set.of(Pattern.SQUAT), Set.of(KETTLEBELL, DUMBBELLS), Set.of(STRENGTH, HYPERTROPHY), Set.of(KNEE),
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
                        null, Level.INTERMEDIATE, Set.of(FULL_BODY, CORE), Set.of(Pattern.CARRY), Set.of(KETTLEBELL, DUMBBELLS),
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

    private static Exercise exercise(int n, String en, String fr, String description, String steps, String video,
                                     Level level, Set<Vocabulary.Muscle> muscles, Set<Pattern> patterns,
                                     Set<Vocabulary.Equipment> equipment, Set<Vocabulary.Goal> goals,
                                     Set<Vocabulary.Contraindication> contraindications, Visibility visibility, String author) {
        return new Exercise(UUID.fromString("70000000-0000-0000-0000-%012d".formatted(n)), Map.of("en", en, "fr", fr),
                Map.of("en", description), Map.of("en", steps), video, level, muscles, patterns, equipment, goals,
                contraindications, visibility, author, List.of(), Instant.parse("2026-01-01T00:00:00Z"));
    }
}
