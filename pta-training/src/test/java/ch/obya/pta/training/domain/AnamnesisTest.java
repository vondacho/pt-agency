package ch.obya.pta.training.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.obya.pta.training.domain.Vocabulary.Contraindication;
import ch.obya.pta.training.domain.Vocabulary.Equipment;
import ch.obya.pta.training.domain.Vocabulary.Level;

class AnamnesisTest {

    private static final Anamnesis.Consent CONSENT = new Anamnesis.Consent(Instant.now(), Anamnesis.CONSENT_TEXT);

    private static Anamnesis of(Level level, Set<Equipment> equipment, Set<Contraindication> conditions, Map<Anamnesis.Question, Boolean> screening) {
        return new Anamnesis(UUID.randomUUID(), 1, null, level, 2, 60, equipment, conditions, null, screening, null, null,
                CONSENT, Instant.now(), null);
    }

    private static Exercise exercise(Level level, Set<Equipment> equipment, Set<Contraindication> contraindications) {
        return new Exercise(UUID.randomUUID(), Map.of("en", "X"), null, null, null, level, null, null, equipment, null,
                contraindications, null, "lea", List.of(), Instant.now());
    }

    @Test
    void sends_to_a_doctor_first_on_any_yes() {
        assertThat(of(null, null, null, Map.of(Anamnesis.Question.CHEST_PAIN, false)).doctorFirst()).isFalse();
        assertThat(of(null, null, null, Map.of(Anamnesis.Question.CHEST_PAIN, false, Anamnesis.Question.DIZZINESS, true)).doctorFirst()).isTrue();
    }

    @Test
    void needs_consent_and_reasonable_figures() {
        assertThatThrownBy(() -> new Anamnesis(UUID.randomUUID(), 1, null, null, 2, 60, null, null, null, null, null, null,
                null, Instant.now(), null)).hasMessageContaining("consent");
        assertThatThrownBy(() -> new Anamnesis(UUID.randomUUID(), 1, null, null, 20, 60, null, null, null, null, null, null,
                CONSENT, Instant.now(), null)).hasMessageContaining("sessions a week");
    }

    @Test
    void always_has_body_weight() {
        assertThat(of(null, Set.of(Equipment.MAT), null, null).equipment()).containsExactlyInAnyOrder(Equipment.MAT, Equipment.NONE);
    }

    @Test
    void fits_exercises_of_the_level_and_equipment_and_flags_conditions() {
        var camille = of(Level.BEGINNER, Set.of(Equipment.MAT), Set.of(Contraindication.KNEE), null);
        assertThat(Matching.of(exercise(Level.BEGINNER, Set.of(Equipment.MAT), Set.of()), camille).suitable()).isTrue();
        var jump = Matching.of(exercise(Level.BEGINNER, Set.of(Equipment.NONE), Set.of(Contraindication.KNEE, Contraindication.HEART)), camille);
        assertThat(jump.suitable()).isFalse();
        assertThat(jump.flags()).containsExactly(Contraindication.KNEE);
        assertThat(Matching.of(exercise(Level.ADVANCED, Set.of(Equipment.NONE), Set.of()), camille).levelOk()).isFalse();
        assertThat(Matching.of(exercise(Level.BEGINNER, Set.of(Equipment.BARBELL), Set.of()), camille).equipmentOk()).isFalse();
    }
}
