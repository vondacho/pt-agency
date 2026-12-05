package ch.obya.pta.training.domain;

import java.util.EnumSet;
import java.util.Set;

import ch.obya.pta.training.domain.Vocabulary.Contraindication;

/**
 * How an exercise fits a client's anamnesis: it <em>suits</em> them when it is of their level or below and needs nothing
 * but the equipment they have; it is <em>flagged</em> with the conditions of theirs it may not suit. Never hidden: the
 * coach decides.
 */
public final class Matching {

    public record Fit(boolean levelOk, boolean equipmentOk, Set<Contraindication> flags) {
        public boolean suitable() {
            return levelOk && equipmentOk && flags.isEmpty();
        }
    }

    private Matching() {
    }

    public static Fit of(Exercise exercise, Anamnesis anamnesis) {
        var flags = EnumSet.noneOf(Contraindication.class);
        flags.addAll(exercise.contraindications());
        flags.retainAll(anamnesis.conditions());
        return new Fit(exercise.level().ordinal() <= anamnesis.level().ordinal(),
                anamnesis.equipment().containsAll(exercise.equipment()), flags);
    }
}
