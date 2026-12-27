package ch.obya.pta.booking.domain.vo;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.util.BookingProblem;

/**
 * Equipment a coach found damaged or missing: it changes no count until the staff settle it.
 *
 * @param use       the session where it was found
 * @param day       the session's
 * @param place     the session's venue; null: none of the business's
 * @param placeName its name then
 * @param settled   what the staff made of it; null: still open
 */
public record EquipmentReport(UUID id, UUID equipment, EquipmentUse use, LocalDate day, UUID place, String placeName, Problem problem,
                              int quantity, String note, EquipmentEntry.By by, Instant at, Settlement settled) {

    public enum Problem {
        DAMAGED, MISSING
    }

    public enum Outcome {
        /** its health was changed */
        HEALTH,
        /** taken off the count */
        REMOVED,
        /** nothing was wrong */
        NOTHING
    }

    public record Settlement(Outcome outcome, EquipmentEntry.By by, Instant at) {
    }

    public EquipmentReport {
        if (problem == null || by == null || use == null) throw invalid("what is wrong, in which session and who says it are required");
        if (quantity < 1 || quantity > EquipmentChange.MOST) throw invalid("a number up to %d is required".formatted(EquipmentChange.MOST));
        note = note == null || note.isBlank() ? null : note.strip();
        if (note != null && note.length() > Equipment.LONGEST_NOTE) throw invalid("%d characters at most".formatted(Equipment.LONGEST_NOTE));
    }

    /** Once only. */
    public EquipmentReport settle(Settlement settlement) {
        if (settled != null) throw BookingProblem.EquipmentReportSettled.toException().get();
        return new EquipmentReport(id, equipment, use, day, place, placeName, problem, quantity, note, by, at, settlement);
    }

    private static RuntimeException invalid(String why) {
        return BookingProblem.EquipmentInvalid.toException(why).get();
    }
}
