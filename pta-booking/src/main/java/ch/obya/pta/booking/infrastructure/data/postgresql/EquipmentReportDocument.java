package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.domain.vo.EquipmentReport;
import ch.obya.pta.booking.domain.vo.EquipmentUse;

import static ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentEntryDocument.text;
import static ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentEntryDocument.uuid;

/** Equipment a coach found damaged or missing, as stored (in PostgreSQL and in MongoDB); without outcome, still open. */
public class EquipmentReportDocument {

    public String equipment;
    public String session;
    public String article;
    public String title;
    public LocalDate day;
    public String place;
    public String placeName;
    public EquipmentReport.Problem problem;
    public int quantity;
    public String note;
    public EquipmentEntry.Role role;
    public String account;
    public String by;
    public Instant at;
    public EquipmentReport.Outcome outcome;
    public EquipmentEntry.Role settledRole;
    public String settledAccount;
    public String settledBy;
    public Instant settledAt;

    public static EquipmentReportDocument of(EquipmentReport r) {
        var d = new EquipmentReportDocument();
        d.equipment = text(r.equipment());
        d.session = text(r.use().session());
        d.article = text(r.use().article());
        d.title = r.use().title();
        d.day = r.day();
        d.place = text(r.place());
        d.placeName = r.placeName();
        d.problem = r.problem();
        d.quantity = r.quantity();
        d.note = r.note();
        d.role = r.by().role();
        d.account = r.by().id();
        d.by = r.by().name();
        d.at = r.at();
        if (r.settled() != null) {
            d.outcome = r.settled().outcome();
            d.settledRole = r.settled().by().role();
            d.settledAccount = r.settled().by().id();
            d.settledBy = r.settled().by().name();
            d.settledAt = r.settled().at();
        }
        return d;
    }

    public EquipmentReport toDomain(String id) {
        return new EquipmentReport(UUID.fromString(id), uuid(equipment), new EquipmentUse(uuid(session), uuid(article), title), day, uuid(place), placeName,
                problem, quantity, note, new EquipmentEntry.By(role, account, by), at,
                outcome == null ? null : new EquipmentReport.Settlement(outcome, new EquipmentEntry.By(settledRole, settledAccount, settledBy), settledAt));
    }
}
