package ch.obya.pta.booking.domain.aggregate;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * A kind of equipment the business owns (mats, a speaker), counted by place and by health.
 *
 * @param archived no longer used, kept for its history
 * @param stock    how many there are, where and in what health; none left: not in it
 */
public record Equipment(UUID id, String name, String note, boolean archived, Map<Slot, Integer> stock) {

    public static final int LONGEST_NAME = 80;
    public static final int LONGEST_NOTE = 300;

    public enum Health {
        /** as it should be */
        GOOD,
        /** still used, to be replaced one day */
        WORN,
        /** not used until repaired */
        TO_REPAIR;

        public boolean usable() {
            return this != TO_REPAIR;
        }
    }

    /** @param place the venue where it is kept; null: no fixed place (a coach's bag, a store) */
    public record Slot(UUID place, Health health) {
        public Slot {
            ifNullThrow(health, invalid("the health is required"));
        }
    }

    public Equipment {
        ifNullThrow(id, CommonProblem.AttributeNotNull.toException("Equipment.id"));
        name = name == null ? "" : name.strip();
        note = note == null || note.isBlank() ? null : note.strip();
        if (name.isEmpty() || name.length() > LONGEST_NAME) throw invalid("a name of %d characters at most is required".formatted(LONGEST_NAME)).get();
        if (note != null && note.length() > LONGEST_NOTE) throw invalid("%d characters at most".formatted(LONGEST_NOTE)).get();
        stock = Map.copyOf(stock);
    }

    public static Equipment of(UUID id, String name, String note) {
        return new Equipment(id, name, note, false, Map.of());
    }

    public Equipment describe(String name, String note, boolean archived) {
        return new Equipment(id, name, note, archived, stock);
    }

    public int count(Slot slot) {
        return stock.getOrDefault(slot, 0);
    }

    /** With the change made to the counts; refused when there is less than it takes. */
    public Equipment with(EquipmentChange change) {
        var from = new Slot(change.place(), change.kind() == EquipmentChange.Kind.USED ? Health.GOOD : change.health());
        var n = change.quantity();
        return switch (change.kind()) {
            case ADDED -> put(from, count(from) + n);
            case REMOVED -> take(from, n);
            case COUNTED -> put(from, n);
            case MOVED -> take(from, n).add(new Slot(change.toPlace(), change.health()), n);
            case HEALTH -> take(from, n).add(new Slot(change.place(), change.toHealth()), n);
            case USED -> this;
        };
    }

    private Equipment add(Slot slot, int n) {
        return put(slot, count(slot) + n);
    }

    private Equipment take(Slot slot, int n) {
        var there = count(slot);
        ifThrow(() -> there < n, BookingProblem.NotEnoughEquipment.toException(name, there));
        return put(slot, there - n);
    }

    private Equipment put(Slot slot, int n) {
        if (n > EquipmentChange.MOST) throw invalid("%d at most".formatted(EquipmentChange.MOST)).get();
        var changed = new HashMap<>(stock);
        if (n == 0) changed.remove(slot);
        else changed.put(slot, n);
        return new Equipment(id, name, note, archived, changed);
    }

    private static java.util.function.Supplier<ch.obya.pta.common.domain.util.Problem.Exception> invalid(String why) {
        return BookingProblem.EquipmentInvalid.toException(why);
    }
}
