package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

import ch.obya.pta.booking.domain.aggregate.Equipment;

/** A kind of equipment and its counts, as stored (in PostgreSQL and in MongoDB). */
public class EquipmentDocument {

    public String name;
    public String note;
    public boolean archived;
    public List<StockDocument> stock = new ArrayList<>();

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
        return d;
    }

    public Equipment toDomain(String id) {
        var counts = new HashMap<Equipment.Slot, Integer>();
        stock.forEach(s -> counts.put(new Equipment.Slot(s.place == null ? null : UUID.fromString(s.place), s.health), s.quantity));
        return new Equipment(UUID.fromString(id), name, note, archived, counts);
    }
}
