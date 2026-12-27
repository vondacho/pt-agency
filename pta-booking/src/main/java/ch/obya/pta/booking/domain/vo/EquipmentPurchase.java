package ch.obya.pta.booking.domain.vo;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import ch.obya.pta.booking.domain.util.BookingProblem;

/**
 * Pieces of a kind of equipment bought together.
 *
 * @param price what one cost, in the business's currency; null: not told
 * @param left  how many of them the business still has
 */
public record EquipmentPurchase(UUID id, LocalDate bought, BigDecimal price, int quantity, int left) {

    private static final BigDecimal DEAREST = new BigDecimal("1000000");

    public EquipmentPurchase {
        require(id != null && bought != null, "the day bought is required");
        require(quantity >= 1 && quantity <= EquipmentChange.MOST, "a number up to %d is required".formatted(EquipmentChange.MOST));
        require(left >= 0 && left <= quantity, "no more are left than were bought");
        requireAmount(price);
    }

    /** An amount of money, if told: cents at most. */
    public static void requireAmount(BigDecimal amount) {
        require(amount == null || amount.signum() >= 0 && amount.compareTo(DEAREST) <= 0 && amount.stripTrailingZeros().scale() <= 2,
                "an amount up to %s, to the cent, is required".formatted(DEAREST));
    }

    public EquipmentPurchase with(LocalDate bought, BigDecimal price) {
        return new EquipmentPurchase(id, bought, price, quantity, left);
    }

    public EquipmentPurchase left(int left) {
        return new EquipmentPurchase(id, bought, price, quantity, left);
    }

    /** What those left cost; zero when not told. */
    public BigDecimal paid() {
        return price == null ? BigDecimal.ZERO : price.multiply(BigDecimal.valueOf(left));
    }

    /** What those left are worth on the day: from what they cost, evenly to nothing over the years (null: what they cost). */
    public BigDecimal value(LocalDate on, Integer lifeYears) {
        if (lifeYears == null) return paid();
        var end = bought.plusYears(lifeYears);
        if (!on.isBefore(end)) return BigDecimal.ZERO;
        if (!on.isAfter(bought)) return paid();
        return paid().multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(on, end)))
                .divide(BigDecimal.valueOf(ChronoUnit.DAYS.between(bought, end)), MathContext.DECIMAL64);
    }

    private static void require(boolean condition, String why) {
        if (!condition) throw BookingProblem.EquipmentInvalid.toException(why).get();
    }
}
