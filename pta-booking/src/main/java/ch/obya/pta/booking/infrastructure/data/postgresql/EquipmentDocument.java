package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.vo.EquipmentPurchase;

/** A kind of equipment and its counts, as stored (in PostgreSQL and in MongoDB). */
public class EquipmentDocument {

    public String name;
    public String note;
    public boolean archived;
    public List<StockDocument> stock = new ArrayList<>();
    // what follows is absent from those stored before
    public boolean labelled;
    public int nextNumber;
    public List<PieceDocument> pieces = new ArrayList<>();
    public Integer lifeYears;
    public List<PurchaseDocument> purchases = new ArrayList<>();
    public Integer maintenanceMonths;
    public LocalDate maintenanceSince;
    public LocalDate maintained;

    public static class PieceDocument {
        public int number;
        public String place;
        public Equipment.Health health;
        public String purchase;
    }

    public static class PurchaseDocument {
        public String id;
        public LocalDate bought;
        public BigDecimal price;
        public int quantity;
        public int left;
    }

    /** So many in this place (a venue's id; absent: no fixed place), in this health. */
    public static class StockDocument {
        public String place;
        public Equipment.Health health;
        public int quantity;
    }

    public static EquipmentDocument of(Equipment e) {
        var d = new EquipmentDocument();
        d.name = e.name();
        d.note = e.note();
        d.archived = e.archived();
        e.stock().forEach((slot, quantity) -> {
            var s = new StockDocument();
            s.place = slot.place() == null ? null : slot.place().toString();
            s.health = slot.health();
            s.quantity = quantity;
            d.stock.add(s);
        });
        d.stock.sort(Comparator.comparing((StockDocument s) -> s.place == null ? "" : s.place).thenComparing(s -> s.health));
        d.labelled = e.labelled();
        d.nextNumber = e.nextNumber();
        e.pieces().forEach(piece -> {
            var p = new PieceDocument();
            p.number = piece.number();
            p.place = piece.slot().place() == null ? null : piece.slot().place().toString();
            p.health = piece.slot().health();
            p.purchase = piece.purchase() == null ? null : piece.purchase().toString();
            d.pieces.add(p);
        });
        d.lifeYears = e.description().lifeYears();
        e.purchases().forEach(purchase -> {
            var p = new PurchaseDocument();
            p.id = purchase.id().toString();
            p.bought = purchase.bought();
            p.price = purchase.price();
            p.quantity = purchase.quantity();
            p.left = purchase.left();
            d.purchases.add(p);
        });
        d.maintenanceMonths = e.maintenance().months();
        d.maintenanceSince = e.maintenance().since();
        d.maintained = e.maintenance().last();
        return d;
    }

    public Equipment toDomain(String id) {
        var counts = new HashMap<Equipment.Slot, Integer>();
        stock.forEach(s -> counts.put(slot(s.place, s.health), s.quantity));
        return new Equipment(UUID.fromString(id), new Equipment.Description(name, note, archived, labelled, lifeYears), counts, nextNumber,
                pieces.stream().map(p -> new Equipment.Piece(p.number, slot(p.place, p.health), p.purchase == null ? null : UUID.fromString(p.purchase))).toList(),
                purchases.stream().map(p -> new EquipmentPurchase(UUID.fromString(p.id), p.bought, p.price, p.quantity, p.left)).toList(),
                new Equipment.Maintenance(maintenanceMonths, maintenanceSince, maintained));
    }

    private static Equipment.Slot slot(String place, Equipment.Health health) {
        return new Equipment.Slot(place == null ? null : UUID.fromString(place), health);
    }
}
