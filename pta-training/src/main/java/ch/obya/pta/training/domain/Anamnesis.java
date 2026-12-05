package ch.obya.pta.training.domain;

import java.time.Instant;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import ch.obya.pta.training.domain.Vocabulary.Contraindication;
import ch.obya.pta.training.domain.Vocabulary.Equipment;
import ch.obya.pta.training.domain.Vocabulary.Goal;
import ch.obya.pta.training.domain.Vocabulary.Level;

/**
 * A client's training profile in a business, one version of it: what they want, how much they train and with what, the
 * conditions to take care of, a health screening, and their consent to the processing of these health data. The client
 * fills it in; a coach reviews it, completing it where needed: each submission or review is a new version.
 *
 * @param conditions the conditions the exercises are checked against (the contraindications' words)
 * @param injuries   the client's own words about injuries, operations, pains
 * @param screening  the answers to the health questions: a yes means seeing a doctor before training harder
 * @param review     the coach's review of this version; none: to review
 */
public record Anamnesis(UUID customer, int version, Set<Goal> goals, Level level, Integer sessionsPerWeek,
                        Integer minutesPerSession, Set<Equipment> equipment, Set<Contraindication> conditions,
                        String injuries, Map<Question, Boolean> screening, String medications, String notes,
                        Consent consent, Instant submittedAt, Review review) {

    /**
     * The health screening, in the spirit of the PAR-Q: one yes and the client should ask a doctor before becoming
     * much more active. The portals word the questions in each language.
     */
    public enum Question {
        /** Told by a doctor of a heart condition or high blood pressure. */
        HEART_OR_BLOOD_PRESSURE,
        /** Chest pain at rest, in daily activities or when active. */
        CHEST_PAIN,
        /** Lost balance from dizziness, or consciousness, in the last 12 months. */
        DIZZINESS,
        /** Another chronic medical condition diagnosed. */
        CHRONIC_CONDITION,
        /** Prescribed medication for a chronic condition. */
        MEDICATION,
        /** A bone, joint or soft tissue problem that activity could make worse. */
        BONE_OR_JOINT,
        /** Told by a doctor to train only under medical supervision. */
        SUPERVISED_ONLY
    }

    /** The client's consent to the processing of their health data, to the wording of {@code text}. */
    public record Consent(Instant at, String text) {
        public Consent {
            if (at == null || text == null || text.isBlank()) throw new IllegalArgumentException("The consent to the processing of health data is required.");
        }
    }

    /** @param coach the reviewing coach's account; {@code notes}: theirs, for the business's coaches only */
    public record Review(String coach, Instant at, String notes) {
    }

    /** The version of the consent's wording the portals show (it changes when the wording does). */
    public static final String CONSENT_TEXT = "health-data-2026-12";

    public Anamnesis {
        if (customer == null) throw new IllegalArgumentException("An anamnesis is a customer's.");
        if (version < 1) throw new IllegalArgumentException("Versions start at 1.");
        if (consent == null) throw new IllegalArgumentException("The consent to the processing of health data is required.");
        goals = goals == null || goals.isEmpty() ? EnumSet.noneOf(Goal.class) : EnumSet.copyOf(goals);
        level = level == null ? Level.BEGINNER : level;
        if (sessionsPerWeek != null && (sessionsPerWeek < 1 || sessionsPerWeek > 14)) throw new IllegalArgumentException("Between 1 and 14 sessions a week.");
        if (minutesPerSession != null && (minutesPerSession < 10 || minutesPerSession > 240)) throw new IllegalArgumentException("Sessions of 10 to 240 minutes.");
        equipment = equipment == null || equipment.isEmpty() ? EnumSet.of(Equipment.NONE) : EnumSet.copyOf(equipment);
        equipment.add(Equipment.NONE); // body weight is always there
        conditions = conditions == null || conditions.isEmpty() ? EnumSet.noneOf(Contraindication.class) : EnumSet.copyOf(conditions);
        injuries = text(injuries, "injuries", 2000);
        medications = text(medications, "medications", 1000);
        notes = text(notes, "notes", 2000);
        var answers = new EnumMap<Question, Boolean>(Question.class);
        if (screening != null) screening.forEach((q, a) -> { if (q != null && a != null) answers.put(q, a); });
        screening = Map.copyOf(answers);
        if (review != null && review.notes() != null && review.notes().length() > 2000) throw new IllegalArgumentException("The coach's notes are at most 2000 characters.");
    }

    /** A yes to a health question: a doctor first. */
    public boolean doctorFirst() {
        return screening.containsValue(Boolean.TRUE);
    }

    public boolean reviewed() {
        return review != null;
    }

    private static String text(String value, String what, int max) {
        if (value == null || value.isBlank()) return null;
        if (value.length() > max) throw new IllegalArgumentException("The %s are at most %d characters.".formatted(what, max));
        return value.strip();
    }
}
