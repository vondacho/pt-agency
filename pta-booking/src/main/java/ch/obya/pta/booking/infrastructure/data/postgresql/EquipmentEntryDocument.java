package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import ch.obya.pta.booking.domain.aggregate.Equipment.Health;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.domain.vo.EquipmentUse;

/** A line of a kind of equipment's history, as stored (in PostgreSQL and in MongoDB). */
public class EquipmentEntryDocument {

    public String equipment;
    public Instant at;
    public LocalDate day;
    public EquipmentEntry.Role role;
    public String account;
    public String by;
    public EquipmentChange.Kind kind;
    public String place;
    public String placeName;
    public Health health;
    public int quantity;
    public String toPlace;
    public String toPlaceName;
    public Health toHealth;
    public EquipmentChange.Reason reason;
    public Integer before;
    public String note;
    public String session;
    public String article;
    public String title;
    public List<Integer> pieces;
    public BigDecimal cost;

    public static EquipmentEntryDocument of(EquipmentEntry e) {
        var d = new EquipmentEntryDocument();
        var c = e.change();
        d.equipment = e.equipment().toString();
        d.at = e.at();
        d.day = e.day();
        if (e.by() != null) {
            d.role = e.by().role();
            d.account = e.by().id();
            d.by = e.by().name();
        }
        d.kind = c.kind();
        d.place = text(c.place());
        d.placeName = e.placeName();
        d.health = c.health();
        d.quantity = c.quantity();
        d.toPlace = text(c.toPlace());
        d.toPlaceName = e.toPlaceName();
        d.toHealth = c.toHealth();
        d.reason = c.reason();
        d.before = e.before();
        d.note = e.note();
        d.pieces = c.pieces().isEmpty() ? null : c.pieces();
        d.cost = e.cost();
        if (e.use() != null) {
            d.session = text(e.use().session());
            d.article = text(e.use().article());
            d.title = e.use().title();
        }
        return d;
    }

    public EquipmentEntry toDomain(String id) {
        return new EquipmentEntry(UUID.fromString(id), UUID.fromString(equipment), at, day,
                role == null ? null : new EquipmentEntry.By(role, account, by),
                new EquipmentChange(kind, uuid(place), health, quantity, uuid(toPlace), toHealth, reason, pieces),
                placeName, toPlaceName, before, note,
                session == null ? null : new EquipmentUse(uuid(session), uuid(article), title), cost);
    }

    static String text(UUID id) {
        return id == null ? null : id.toString();
    }

    static UUID uuid(String id) {
        return id == null ? null : UUID.fromString(id);
    }
}
