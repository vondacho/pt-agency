package ch.obya.pta.booking.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.aggregate.Equipment.Description;
import ch.obya.pta.booking.domain.aggregate.Equipment.Health;
import ch.obya.pta.booking.domain.aggregate.Equipment.Piece;
import ch.obya.pta.booking.domain.aggregate.Equipment.Slot;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.booking.domain.vo.EquipmentChange.Kind;
import ch.obya.pta.booking.domain.vo.EquipmentChange.Reason;
import ch.obya.pta.booking.domain.vo.EquipmentPurchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Numbered pieces, what they are worth, and when they are to be maintained. */
class EquipmentTest {

    static final UUID STUDIO = UUID.randomUUID();
    static final LocalDate DAY = LocalDate.of(2024, 1, 31);

    static Equipment kind() {
        return Equipment.of(UUID.randomUUID(), "Reformer", null);
    }

    static Equipment labelled(Equipment e, boolean labelled) {
        return e.describe(new Description(e.name(), null, false, labelled, e.description().lifeYears()));
    }

    static Equipment lasting(Equipment e, Integer years) {
        return e.describe(new Description(e.name(), null, false, e.labelled(), years));
    }

    static EquipmentPurchase bought(LocalDate day, String price, int n) {
        return new EquipmentPurchase(UUID.randomUUID(), day, price == null ? null : new BigDecimal(price), n, n);
    }

    static EquipmentChange added(UUID place, int n) {
        return new EquipmentChange(Kind.ADDED, place, Health.GOOD, n, null, null, null);
    }

    static EquipmentChange removed(UUID place, Integer... pieces) {
        return new EquipmentChange(Kind.REMOVED, place, Health.GOOD, pieces.length, null, null, Reason.LOST, List.of(pieces));
    }

    static List<Integer> numbers(Equipment e) {
        return e.pieces().stream().map(Piece::number).toList();
    }

    static void theCountsAreThePieces(Equipment e) {
        assertThat(e.total()).isEqualTo(e.pieces().size());
        e.stock().forEach((slot, n) -> assertThat(e.numbers(slot)).hasSize(n));
    }

    @Test
    void a_number_is_never_used_again() {
        var e = labelled(kind().with(added(STUDIO, 2)).with(added(null, 1)), true);
        assertThat(numbers(e)).containsExactly(1, 2, 3);
        assertThat(e.numbers(new Slot(null, Health.GOOD))).containsExactly(1);
        e = e.with(removed(STUDIO, 3)).with(added(STUDIO, 1));
        assertThat(numbers(e)).containsExactly(1, 2, 4);
        theCountsAreThePieces(e);
        var without = labelled(e, false);
        assertThat(without.pieces()).isEmpty();
        assertThat(without.stock()).isEqualTo(e.stock());
        assertThat(numbers(labelled(without, true))).containsExactly(5, 6, 7);
    }

    @Test
    void a_change_names_the_pieces_there() {
        var e = labelled(kind().with(added(STUDIO, 3)), true);
        var moved = e.with(new EquipmentChange(Kind.MOVED, STUDIO, Health.GOOD, 1, null, null, null, List.of(2)));
        assertThat(moved.numbers(new Slot(null, Health.GOOD))).containsExactly(2);
        theCountsAreThePieces(moved);
        var broken = moved.with(new EquipmentChange(Kind.HEALTH, null, Health.GOOD, 1, null, Health.TO_REPAIR, null, List.of(2)));
        assertThat(broken.stock()).isEqualTo(Map.of(new Slot(STUDIO, Health.GOOD), 2, new Slot(null, Health.TO_REPAIR), 1));
        // elsewhere, unknown, not as many, none named, counted
        for (var wrong : List.of(removed(STUDIO, 2), removed(STUDIO, 9),
                new EquipmentChange(Kind.REMOVED, STUDIO, Health.GOOD, 2, null, null, Reason.LOST, List.of(1)),
                new EquipmentChange(Kind.REMOVED, STUDIO, Health.GOOD, 1, null, null, Reason.LOST),
                new EquipmentChange(Kind.COUNTED, STUDIO, Health.GOOD, 1, null, null, null))) {
            assertThatThrownBy(() -> moved.with(wrong)).isInstanceOf(RuntimeException.class);
        }
        assertThatThrownBy(() -> kind().with(added(STUDIO, 3)).with(removed(STUDIO, 1))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> e.with(added(STUDIO, Equipment.MOST_PIECES))).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> labelled(kind().with(added(STUDIO, Equipment.MOST_PIECES + 1)), true)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void the_value_goes_evenly_to_nothing() {
        var e = lasting(kind().with(added(STUDIO, 2), bought(DAY, "1000", 2)).with(added(STUDIO, 1)), 4);
        assertThat(e.worth(DAY)).isEqualTo(new Equipment.Worth(new BigDecimal("2000.00"), new BigDecimal("2000.00"), 1));
        // two years of four: 731 of 1461 days
        assertThat(e.worth(DAY.plusYears(2)).value()).isEqualByComparingTo("999.32");
        assertThat(e.worth(DAY.plusYears(4)).value()).isZero();
        assertThat(e.worth(DAY.plusYears(9)).value()).isZero();
        // not bought yet
        assertThat(e.worth(DAY.minusDays(1)).paid()).isZero();
        assertThat(lasting(e, null).worth(DAY.plusYears(9)).value()).isEqualByComparingTo("2000");
    }

    @Test
    void the_oldest_leave_first_after_those_of_no_known_purchase() {
        var e = kind().with(added(STUDIO, 1)).with(added(STUDIO, 2), bought(DAY.plusYears(1), "30", 2)).with(added(STUDIO, 2), bought(DAY, "20", 2));
        assertThat(e.without()).isEqualTo(1);
        var one = e.with(new EquipmentChange(Kind.REMOVED, STUDIO, Health.GOOD, 1, null, null, Reason.SOLD));
        assertThat(one.worth(DAY.plusYears(2)).paid()).isEqualByComparingTo("100");
        var counted = one.with(new EquipmentChange(Kind.COUNTED, STUDIO, Health.GOOD, 1, null, null, null));
        assertThat(counted.worth(DAY.plusYears(2)).paid()).isEqualByComparingTo("30");
        var more = counted.with(new EquipmentChange(Kind.COUNTED, STUDIO, Health.GOOD, 4, null, null, null));
        assertThat(more.worth(DAY.plusYears(2))).isEqualTo(new Equipment.Worth(new BigDecimal("30.00"), new BigDecimal("30.00"), 3));
        // told later when they were bought: no more than there are
        assertThat(more.purchase(bought(DAY, "5", 3)).worth(DAY.plusYears(2)).paid()).isEqualByComparingTo("45");
        assertThatThrownBy(() -> more.purchase(bought(DAY, "5", 4))).isInstanceOf(RuntimeException.class);
    }

    @Test
    void a_piece_leaves_with_its_own_price() {
        var e = labelled(kind(), true).with(added(STUDIO, 1), bought(DAY, "20", 1)).with(added(STUDIO, 1), bought(DAY.plusYears(1), "30", 1));
        assertThat(e.with(removed(STUDIO, 2)).worth(DAY.plusYears(2)).paid()).isEqualByComparingTo("20");
        // those numbered later: the oldest purchase has the lowest numbers, after those of none known
        var later = labelled(kind().with(added(STUDIO, 1)).with(added(STUDIO, 1), bought(DAY.plusYears(1), "30", 1))
                .with(added(STUDIO, 1), bought(DAY, "20", 1)), true);
        assertThat(later.with(removed(STUDIO, 1)).worth(DAY.plusYears(2)).paid()).isEqualByComparingTo("50");
        assertThat(later.with(removed(STUDIO, 2)).worth(DAY.plusYears(2)).paid()).isEqualByComparingTo("30");
        // and corrected
        var purchase = later.purchases().getFirst().id();
        assertThat(later.correct(purchase, DAY, new BigDecimal("21.5")).worth(DAY.plusYears(2)).paid()).isEqualByComparingTo("51.5");
        assertThatThrownBy(() -> later.correct(UUID.randomUUID(), DAY, null)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void maintenance_is_due_so_many_months_after_the_last() {
        var today = LocalDate.of(2026, 5, 10);
        var e = kind().maintainedEvery(1, today);
        assertThat(e.maintenanceDue()).isNull(); // there is none
        assertThat(e.with(added(STUDIO, 1)).maintenanceDue()).isEqualTo(LocalDate.of(2026, 6, 10));
        e = e.with(added(STUDIO, 1), bought(DAY, null, 1));
        assertThat(e.maintenanceDue()).isEqualTo(LocalDate.of(2024, 2, 29)); // a month after 31 January
        assertThat(e.maintained(today).maintained(DAY).maintenanceDue()).isEqualTo(LocalDate.of(2026, 6, 10));
        assertThat(e.maintainedEvery(null, today).maintenanceDue()).isNull();
    }

    @Test
    void an_amount_is_money() {
        for (var wrong : List.of("-1", "1.234", "1000001")) assertThatThrownBy(() -> bought(DAY, wrong, 1)).isInstanceOf(RuntimeException.class);
    }
}
