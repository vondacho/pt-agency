package ch.obya.pta.booking.infrastructure;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * What Jackson reads and writes outside the REST endpoints (which Quarkus registers itself), by name (some are not
 * public): the documents stored as JSON (pta-storage), their nested classes and the domain types they hold, and the
 * messages kept or received as JSON. A native image keeps the reflection data of these classes only. A new document
 * class goes here too.
 */
@RegisterForReflection(classNames = {
        "ch.obya.pta.booking.domain.entity.Booking$Attendance",
        "ch.obya.pta.booking.domain.entity.Booking$Status",
        "ch.obya.pta.booking.domain.aggregate.Equipment$Health",
        "ch.obya.pta.booking.domain.vo.EquipmentChange$Kind",
        "ch.obya.pta.booking.domain.vo.EquipmentChange$Reason",
        "ch.obya.pta.booking.domain.vo.EquipmentEntry$Role",
        "ch.obya.pta.booking.domain.vo.EquipmentNeeds$Per",
        "ch.obya.pta.booking.domain.vo.EquipmentReport$Outcome",
        "ch.obya.pta.booking.domain.vo.EquipmentReport$Problem",
        "ch.obya.pta.booking.domain.vo.Format",
        "ch.obya.pta.booking.infrastructure.data.postgresql.AvailabilityDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.AvailabilityDocument$DaysOffDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.AvailabilityDocument$HoursDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentDocument$PieceDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentDocument$PurchaseDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentDocument$StockDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentEntryDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentNeedsDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentNeedsDocument$NeedDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentReportDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.InstructorDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.RatingDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument$BookingDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument$Loaded",
        "ch.obya.pta.booking.infrastructure.data.postgresql.VenueDocument",
        "ch.obya.pta.booking.infrastructure.data.postgresql.VenueDocument$PositionDocument",
        "ch.obya.pta.booking.domain.event.ClientNews$Kind",
        "ch.obya.pta.booking.domain.event.ClientNews$Moment",
        "ch.obya.pta.booking.domain.event.ClientNews$Paid",
        "ch.obya.pta.booking.domain.event.ClientNews$Status",
        "ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage",
        "ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage$Told"
})
public final class NativeReflection {

    private NativeReflection() {
    }
}
