package ch.obya.pta.booking.domain.vo;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import ch.obya.pta.booking.domain.aggregate.Equipment.Health;
import ch.obya.pta.booking.domain.util.BookingProblem;

/**
 * What happens to some pieces of a kind of equipment.
 *
 * @param place    where they are; null: no fixed place
 * @param health   theirs; none for a use
 * @param quantity how many; for {@code COUNTED}, how many there are
 * @param toPlace  for {@code MOVED}: where to; null: no fixed place
 * @param toHealth for {@code HEALTH}: what it becomes
 * @param reason   for {@code REMOVED}: why they are no longer there
 * @param pieces   the numbers of those concerned, when each has one
 */
public record EquipmentChange(Kind kind, UUID place, Health health, int quantity, UUID toPlace, Health toHealth, Reason reason,
                              List<Integer> pieces) {

    public static final int MOST = 10_000;

    public enum Kind {
        ADDED, REMOVED, MOVED,
        /** found better or worse than it was, or repaired */
        HEALTH,
        /** counted again: what the count says replaces what was known */
        COUNTED,
        /** used: the counts stay as they are */
        USED,
        /** maintained, all of them: the counts stay as they are */
        MAINTAINED
    }

    public enum Reason {
        BROKEN, LOST, SOLD, GIVEN
    }

    /** Of pieces without a number. */
    public EquipmentChange(Kind kind, UUID place, Health health, int quantity, UUID toPlace, Health toHealth, Reason reason) {
        this(kind, place, health, quantity, toPlace, toHealth, reason, null);
    }

    /** The same, of the pieces with these numbers. */
    public EquipmentChange of(List<Integer> pieces) {
        return new EquipmentChange(kind, place, health, quantity, toPlace, toHealth, reason, pieces);
    }

    public EquipmentChange {
        pieces = pieces == null ? List.of() : pieces.stream().distinct().sorted().toList();
        require(kind != null, "what happened is required");
        require(quantity >= (kind == Kind.COUNTED ? 0 : 1) && quantity <= MOST, "a number up to %d is required".formatted(MOST));
        require((kind == Kind.USED || kind == Kind.MAINTAINED) == (health == null), "its health is required, but for a use");
        require(kind == Kind.MOVED || toPlace == null, "only what is moved has a new place");
        require(kind != Kind.MOVED || !Objects.equals(place, toPlace), "it is there already");
        require((kind == Kind.HEALTH) == (toHealth != null), "a new health is for a change of health");
        require(kind != Kind.HEALTH || health != toHealth, "it is so already");
        require((kind == Kind.REMOVED) == (reason != null), "a reason is for what is removed");
    }

    private static void require(boolean condition, String why) {
        if (!condition) throw BookingProblem.EquipmentInvalid.toException(why).get();
    }
}
