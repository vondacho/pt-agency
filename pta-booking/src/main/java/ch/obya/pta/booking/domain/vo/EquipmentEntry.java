package ch.obya.pta.booking.domain.vo;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.util.BookingProblem;

/**
 * A line of a kind of equipment's history: never changed once written.
 *
 * @param day         when it happened, told by who writes it for a use
 * @param by          who wrote it; null: the application itself
 * @param placeName   the place's name then: a venue may be renamed or removed since
 * @param before      for a count: how many were known
 * @param use         the session it was used in; null: not a session's use
 * @param cost        for maintenance: what it cost; null: not told
 */
public record EquipmentEntry(UUID id, UUID equipment, Instant at, LocalDate day, By by, EquipmentChange change,
                             String placeName, String toPlaceName, Integer before, String note, EquipmentUse use, BigDecimal cost) {

    public enum Role {
        OWNER, STAFF, COACH
    }

    /** @param id the account (the identity provider's subject) */
    public record By(Role role, String id, String name) {
        public By {
            if (role == null || id == null || id.isBlank()) throw BookingProblem.EquipmentInvalid.toException("who does it is required").get();
        }
    }

    public EquipmentEntry {
        EquipmentPurchase.requireAmount(cost);
        note = note == null || note.isBlank() ? null : note.strip();
        if (note != null && note.length() > Equipment.LONGEST_NOTE) {
            throw BookingProblem.EquipmentInvalid.toException("%d characters at most".formatted(Equipment.LONGEST_NOTE)).get();
        }
    }
}
