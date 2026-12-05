package ch.obya.pta.training.domain;

/**
 * The words exercises are described with: fixed, so that a library can be filtered and matched against a client's
 * profile (their level, the equipment they have, their goals, their conditions). The portals name them in each
 * language.
 */
public final class Vocabulary {

    private Vocabulary() {
    }

    /** In this order: an exercise suits a client of its level or above. */
    public enum Level {BEGINNER, INTERMEDIATE, ADVANCED}

    public enum Muscle {CHEST, BACK, SHOULDERS, ARMS, CORE, GLUTES, QUADRICEPS, HAMSTRINGS, CALVES, FULL_BODY}

    public enum Pattern {SQUAT, HINGE, LUNGE, PUSH, PULL, CARRY, ROTATION, LOCOMOTION, ISOMETRIC, DANCE}

    /** {@code NONE}: body weight only. */
    public enum Equipment {NONE, MAT, DUMBBELLS, KETTLEBELL, BARBELL, BANDS, TRX, BENCH, PULL_UP_BAR, BOX, BALL, MACHINE}

    public enum Goal {STRENGTH, HYPERTROPHY, ENDURANCE, CARDIO, MOBILITY, BALANCE, REHAB, WEIGHT_LOSS, COORDINATION}

    /**
     * Conditions an exercise may not suit; a client's anamnesis names theirs with the same words, so that the
     * exercises are flagged for them.
     */
    public enum Contraindication {
        KNEE, LOWER_BACK, SHOULDER, NECK, HIP, ANKLE, WRIST, PREGNANCY, HYPERTENSION, HEART, OSTEOPOROSIS
    }

    /**
     * Who may use an exercise: its business only; every business of the platform, free; the businesses that buy a pack
     * holding it.
     */
    public enum Visibility {PRIVATE, SHARED, FOR_SALE}

    /** The languages exercises are written in (the portals'). */
    public static final java.util.List<String> LANGUAGES = java.util.List.of("fr", "en", "de", "es", "pt");
}
