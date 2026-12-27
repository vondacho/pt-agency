package ch.obya.pta.booking.domain.aggregate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.booking.domain.vo.EquipmentPurchase;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.util.Problem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * A kind of equipment the business owns (mats, a speaker), counted by place and by health.
 *
 * @param stock     how many there are, where and in what health; none left: not in it
 * @param pieces    when each piece is labelled: every one of them, by number; the stock is then theirs
 * @param purchases what is known of when they were bought, and for how much; those not in it: nothing is
 */
public record Equipment(UUID id, Description description, Map<Slot, Integer> stock, int nextNumber, List<Piece> pieces,
                        List<EquipmentPurchase> purchases, Maintenance maintenance) {

    public static final int LONGEST_NAME = 80;
    public static final int LONGEST_NOTE = 300;
    /** a piece is a label to print, and a line to read */
    public static final int MOST_PIECES = 500;
    private static final int MOST_YEARS = 50;
    private static final int MOST_MONTHS = 120;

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

    /**
     * @param archived  no longer used, kept for its history
     * @param labelled  each piece has a number and a label of its own
     * @param lifeYears how long one lasts: its value goes over it; null: not told
     */
    public record Description(String name, String note, boolean archived, boolean labelled, Integer lifeYears) {
        public Description {
            name = name == null ? "" : name.strip();
            note = note == null || note.isBlank() ? null : note.strip();
            if (name.isEmpty() || name.length() > LONGEST_NAME) throw invalid("a name of %d characters at most is required".formatted(LONGEST_NAME)).get();
            if (note != null && note.length() > LONGEST_NOTE) throw invalid("%d characters at most".formatted(LONGEST_NOTE)).get();
            if (lifeYears != null && (lifeYears < 1 || lifeYears > MOST_YEARS)) throw invalid("%d years at most".formatted(MOST_YEARS)).get();
        }
    }

    /** @param place the venue where it is kept; null: no fixed place (a coach's bag, a store) */
    public record Slot(UUID place, Health health) {
        public Slot {
            ifNullThrow(health, invalid("the health is required"));
        }
    }

    /**
     * @param number   its own: never another piece's, even once it is gone
     * @param purchase it was bought in; null: not known
     */
    public record Piece(int number, Slot slot, UUID purchase) {
        Piece at(Slot slot) {
            return new Piece(number, slot, purchase);
        }

        Piece boughtIn(UUID purchase) {
            return new Piece(number, slot, purchase);
        }
    }

    /**
     * @param months every so many; null: none planned
     * @param since  when that was told
     * @param last   when it was done last; null: never
     */
    public record Maintenance(Integer months, LocalDate since, LocalDate last) {
        static final Maintenance NONE = new Maintenance(null, null, null);

        public Maintenance {
            if (months != null && (months < 1 || months > MOST_MONTHS)) throw invalid("%d months at most".formatted(MOST_MONTHS)).get();
        }

        Maintenance every(Integer months, LocalDate today) {
            return new Maintenance(months, months == null ? null : since == null ? today : since, last);
        }
    }

    /** What the pieces cost and are worth, and how many are of a price not told. */
    public record Worth(BigDecimal paid, BigDecimal value, int unpriced) {
    }

    public Equipment {
        ifNullThrow(id, CommonProblem.AttributeNotNull.toException("Equipment.id"));
        stock = Map.copyOf(stock);
        pieces = pieces.stream().sorted(Comparator.comparingInt(Piece::number)).toList();
        purchases = purchases.stream().sorted(Comparator.comparing(EquipmentPurchase::bought)).toList();
        maintenance = maintenance == null ? Maintenance.NONE : maintenance;
        nextNumber = Math.max(1, nextNumber);
    }

    public static Equipment of(UUID id, String name, String note) {
        return new Equipment(id, new Description(name, note, false, false, null), Map.of(), 1, List.of(), List.of(), null);
    }

    public String name() {
        return description.name();
    }

    public String note() {
        return description.note();
    }

    public boolean archived() {
        return description.archived();
    }

    public boolean labelled() {
        return description.labelled();
    }

    /** Described anew. Its pieces are numbered once it is to be labelled, and are no more once it is not. */
    public Equipment describe(Description description) {
        var numbered = new ArrayList<Piece>();
        var next = nextNumber;
        if (description.labelled() && !labelled()) {
            var slots = stock.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator
                    .comparing((Slot s) -> s.place() == null ? "" : s.place().toString()).thenComparing(Slot::health))).toList();
            for (var s : slots) {
                for (int i = 0; i < s.getValue(); i++) numbered.add(new Piece(next++, s.getKey(), null));
            }
            requireFew(numbered);
            // which one was bought when is not known: as they leave, those of no known purchase come first
            var at = without();
            for (var p : purchases) {
                for (int i = 0; i < p.left(); i++, at++) numbered.set(at, numbered.get(at).boughtIn(p.id()));
            }
        } else if (description.labelled()) {
            numbered.addAll(pieces);
        }
        return new Equipment(id, description, stock, next, numbered, purchases, maintenance);
    }

    /** To be maintained every so many months; null: no more. */
    public Equipment maintainedEvery(Integer months, LocalDate today) {
        return new Equipment(id, description, stock, nextNumber, pieces, purchases, maintenance.every(months, today));
    }

    public int count(Slot slot) {
        return stock.getOrDefault(slot, 0);
    }

    public int total() {
        return stock.values().stream().mapToInt(Integer::intValue).sum();
    }

    /** How many are of no known purchase. */
    public int without() {
        return total() - purchases.stream().mapToInt(EquipmentPurchase::left).sum();
    }

    /** The numbers of the pieces there. */
    public List<Integer> numbers(Slot slot) {
        return pieces.stream().filter(p -> p.slot().equals(slot)).map(Piece::number).toList();
    }

    /** When it is to be maintained; null: not planned, or there is none. */
    public LocalDate maintenanceDue() {
        if (maintenance.months() == null || total() == 0) return null;
        var from = maintenance.last() != null ? maintenance.last()
                : purchases.stream().filter(p -> p.left() > 0).map(EquipmentPurchase::bought).findFirst().orElse(maintenance.since());
        return from.plusMonths(maintenance.months());
    }

    public Worth worth(LocalDate on) {
        var owned = purchases.stream().filter(p -> p.price() != null).toList();
        var there = owned.stream().filter(p -> !p.bought().isAfter(on)).toList();
        return new Worth(sum(there.stream().map(EquipmentPurchase::paid).toList()),
                sum(there.stream().map(p -> p.value(on, description.lifeYears())).toList()),
                total() - owned.stream().mapToInt(EquipmentPurchase::left).sum());
    }

    private static BigDecimal sum(List<BigDecimal> amounts) {
        return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
    }

    /** With the change made to the counts; refused when there is less than it takes, or when the pieces named are not there. */
    public Equipment with(EquipmentChange change) {
        return with(change, null);
    }

    /** @param purchase for {@code ADDED}: what is known of when they were bought; null: nothing */
    public Equipment with(EquipmentChange change, EquipmentPurchase purchase) {
        if (change.kind() == EquipmentChange.Kind.USED || change.kind() == EquipmentChange.Kind.MAINTAINED) return this;
        var from = new Slot(change.place(), change.health());
        var n = change.quantity();
        if (labelled()) return named(change, from, purchase);
        ifThrow(() -> !change.pieces().isEmpty(), invalid("its pieces have no number"));
        return switch (change.kind()) {
            case ADDED -> bought(put(from, count(from) + n), purchase);
            case REMOVED -> take(from, n).gone();
            case COUNTED -> put(from, n).gone();
            case MOVED -> take(from, n).add(new Slot(change.toPlace(), change.health()), n);
            case HEALTH -> take(from, n).add(new Slot(change.place(), change.toHealth()), n);
            case USED, MAINTAINED -> this;
        };
    }

    private Equipment named(EquipmentChange change, Slot from, EquipmentPurchase purchase) {
        var kept = new ArrayList<>(pieces);
        if (change.kind() == EquipmentChange.Kind.ADDED) {
            for (int i = 0; i < change.quantity(); i++) kept.add(new Piece(nextNumber + i, from, purchase == null ? null : purchase.id()));
            requireFew(kept);
            return bought(of(kept, nextNumber + change.quantity(), purchases), purchase);
        }
        ifThrow(() -> change.kind() == EquipmentChange.Kind.COUNTED, invalid("each piece has a number: take off those that are not there"));
        ifThrow(() -> change.pieces().size() != change.quantity(), invalid("the numbers of the pieces are required"));
        var there = numbers(from);
        ifThrow(() -> !there.containsAll(change.pieces()), BookingProblem.NotEnoughEquipment.toException(name(), there.size()));
        var left = purchases;
        if (change.kind() == EquipmentChange.Kind.REMOVED) {
            for (var gone : pieces.stream().filter(p -> change.pieces().contains(p.number())).toList()) {
                left = left.stream().map(p -> p.id().equals(gone.purchase()) ? p.left(p.left() - 1) : p).toList();
            }
            kept.removeIf(p -> change.pieces().contains(p.number()));
        } else {
            var to = change.kind() == EquipmentChange.Kind.MOVED ? new Slot(change.toPlace(), change.health()) : new Slot(change.place(), change.toHealth());
            kept.replaceAll(p -> change.pieces().contains(p.number()) ? p.at(to) : p);
        }
        return of(kept, nextNumber, left);
    }

    /** Of these numbered pieces: the counts are theirs. */
    private Equipment of(List<Piece> pieces, int next, List<EquipmentPurchase> purchases) {
        var counts = new HashMap<Slot, Integer>();
        pieces.forEach(p -> counts.merge(p.slot(), 1, Integer::sum));
        return new Equipment(id, description, counts, next, pieces, purchases, maintenance);
    }

    private static void requireFew(List<Piece> pieces) {
        ifThrow(() -> pieces.size() > MOST_PIECES, invalid("%d pieces with a label of their own at most".formatted(MOST_PIECES)));
    }

    /** Maintained on the day. */
    public Equipment maintained(LocalDate day) {
        var last = maintenance.last() == null || day.isAfter(maintenance.last()) ? day : maintenance.last();
        return new Equipment(id, description, stock, nextNumber, pieces, purchases, new Maintenance(maintenance.months(), maintenance.since(), last));
    }

    /** Tells when some of those of no known purchase were bought. */
    public Equipment purchase(EquipmentPurchase purchase) {
        ifThrow(() -> purchase.left() > without(), BookingProblem.NotEnoughEquipment.toException(name(), without()));
        var theirs = new ArrayList<>(pieces);
        var n = purchase.left();
        for (int i = 0; i < theirs.size() && n > 0; i++) {
            if (theirs.get(i).purchase() != null) continue;
            theirs.set(i, theirs.get(i).boughtIn(purchase.id()));
            n--;
        }
        return new Equipment(id, description, stock, nextNumber, theirs, plus(purchase), maintenance);
    }

    /** Corrects when some were bought, and for how much. */
    public Equipment correct(UUID purchase, LocalDate bought, BigDecimal price) {
        ifThrow(() -> purchases.stream().noneMatch(p -> p.id().equals(purchase)), CommonProblem.EntityNotFound.toException("EquipmentPurchase", purchase));
        return new Equipment(id, description, stock, nextNumber, pieces,
                purchases.stream().map(p -> p.id().equals(purchase) ? p.with(bought, price) : p).toList(), maintenance);
    }

    private Equipment bought(Equipment changed, EquipmentPurchase purchase) {
        return purchase == null ? changed
                : new Equipment(id, description, changed.stock, changed.nextNumber, changed.pieces, plus(purchase), maintenance);
    }

    private List<EquipmentPurchase> plus(EquipmentPurchase purchase) {
        var all = new ArrayList<>(purchases);
        all.add(purchase);
        return all;
    }

    /** Some left, the counts being changed already: first those of no known purchase, then the oldest. */
    private Equipment gone() {
        var left = new ArrayList<EquipmentPurchase>();
        // those of a purchase in excess of what there is now
        var excess = Math.max(0, -without());
        for (var p : purchases) {
            var out = Math.min(excess, p.left());
            excess -= out;
            left.add(p.left(p.left() - out));
        }
        return new Equipment(id, description, stock, nextNumber, pieces, left, maintenance);
    }

    private Equipment add(Slot slot, int n) {
        return put(slot, count(slot) + n);
    }

    private Equipment take(Slot slot, int n) {
        var there = count(slot);
        ifThrow(() -> there < n, BookingProblem.NotEnoughEquipment.toException(name(), there));
        return put(slot, there - n);
    }

    private Equipment put(Slot slot, int n) {
        if (n > EquipmentChange.MOST) throw invalid("%d at most".formatted(EquipmentChange.MOST)).get();
        var changed = new HashMap<>(stock);
        if (n == 0) changed.remove(slot);
        else changed.put(slot, n);
        return new Equipment(id, description, changed, nextNumber, pieces, purchases, maintenance);
    }

    private static Supplier<Problem.Exception> invalid(String why) {
        return BookingProblem.EquipmentInvalid.toException(why);
    }
}
