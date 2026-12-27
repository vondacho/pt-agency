package ch.obya.pta.booking.infrastructure.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.EquipmentPlanService;
import ch.obya.pta.booking.application.EquipmentService;
import ch.obya.pta.booking.application.EquipmentService.Bought;
import ch.obya.pta.booking.application.EquipmentService.Described;
import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.aggregate.Equipment.Health;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.common.infrastructure.web.HttpProblem;

/** The equipment the business owns. For its staff: the portals check who asks, and say who it is ({@code by}). */
@Produces({"application/json", "application/problem+json"})
@Path("/equipment")
public class EquipmentResource {

    private static final int MOST_LINES = 500;

    private static final int MOST_DAYS = 366;

    @Inject
    EquipmentService service;

    @Inject
    EquipmentPlanService plan;

    /** @param venue null: no fixed place */
    public record StockDto(UUID venue, Health health, int quantity) {
    }

    public record PieceDto(int number, UUID venue, Health health) {
    }

    /** @param price what one cost; null: not told */
    public record PurchaseDto(UUID id, LocalDate bought, BigDecimal price, int quantity, int left) {
    }

    /**
     * @param pieces         when each has a label of its own: every one, by number
     * @param purchases      of those there still are, the oldest first; {@code unknown}: how many are of none known
     * @param maintained     when it was last; {@code maintenanceDue}: when it is to be
     */
    public record EquipmentDto(UUID id, String name, String note, boolean archived, List<StockDto> stock, boolean labelled, List<PieceDto> pieces,
                               Integer lifeYears, List<PurchaseDto> purchases, int unknown, Integer maintenanceMonths, LocalDate maintained,
                               LocalDate maintenanceDue) {
        static EquipmentDto from(Equipment e) {
            return new EquipmentDto(e.id(), e.name(), e.note(), e.archived(), e.stock().entrySet().stream()
                    .map(s -> new StockDto(s.getKey().place(), s.getKey().health(), s.getValue()))
                    .sorted(Comparator.comparing((StockDto s) -> s.venue() == null ? "" : s.venue().toString()).thenComparing(StockDto::health))
                    .toList(),
                    e.labelled(), e.pieces().stream().map(p -> new PieceDto(p.number(), p.slot().place(), p.slot().health())).toList(),
                    e.description().lifeYears(), e.purchases().stream().filter(p -> p.left() > 0)
                            .map(p -> new PurchaseDto(p.id(), p.bought(), p.price(), p.quantity(), p.left())).toList(), e.without(),
                    e.maintenance().months(), e.maintenance().last(), e.maintenanceDue());
        }
    }

    /** @param labelled left out, as the next two: as it is; {@code lifeYears}, {@code maintenanceMonths}: 0 for none */
    public record EquipmentInput(String name, String note, boolean archived, Boolean labelled, Integer lifeYears, Integer maintenanceMonths) {
    }

    /** @param bought the day (default: today); {@code price}: what one cost; {@code quantity}: how many, for those of no known purchase */
    public record PurchaseInput(LocalDate bought, BigDecimal price, Integer quantity) {
    }

    public record MaintenanceInput(LocalDate day, String note, BigDecimal cost, ByDto by) {
    }

    /** @param unpriced how many are of a price not told */
    public record WorthDto(UUID equipment, BigDecimal paid, BigDecimal value, int unpriced) {
    }

    public record ByDto(EquipmentEntry.Role role, String id, String name) {
        EquipmentEntry.By toDomain() {
            return new EquipmentEntry.By(role, id, name);
        }
    }

    /**
     * @param quantity how many; for {@code COUNTED}, how many there are
     * @param day      for {@code USED}: when, today or before (default: today)
     * @param pieces   the numbers of those concerned, when each has one; those added get theirs
     * @param bought   for {@code ADDED}: the day (default: today), and {@code price}: what one cost
     */
    public record EntryInput(EquipmentChange.Kind kind, UUID venue, Health health, Integer quantity, UUID toVenue, Health toHealth,
                             EquipmentChange.Reason reason, LocalDate day, String note, ByDto by,
                             List<Integer> pieces, LocalDate bought, BigDecimal price) {
        EquipmentChange change() {
            return new EquipmentChange(kind, venue, health, quantity, toVenue, toHealth, reason, pieces);
        }

        Bought purchase() {
            return bought == null && price == null ? null : new Bought(bought, price);
        }
    }

    /** @param before for {@code COUNTED}: how many were known; {@code by}: null when the application did it; {@code session}: used in, of the class {@code article} */
    public record EntryDto(UUID id, Instant at, LocalDate day, ByDto by, EquipmentChange.Kind kind, UUID venue, String venueName, Health health,
                           int quantity, UUID toVenue, String toVenueName, Health toHealth, EquipmentChange.Reason reason, Integer before,
                           String note, UUID session, UUID article, String title, List<Integer> pieces, BigDecimal cost) {
        static EntryDto from(EquipmentEntry e) {
            var c = e.change();
            return new EntryDto(e.id(), e.at(), e.day(), e.by() == null ? null : new ByDto(e.by().role(), e.by().id(), e.by().name()),
                    c.kind(), c.place(), e.placeName(), c.health(), c.quantity(), c.toPlace(), e.toPlaceName(), c.toHealth(), c.reason(),
                    e.before(), e.note(),
                    e.use() == null ? null : e.use().session(), e.use() == null ? null : e.use().article(), e.use() == null ? null : e.use().title(),
                    c.pieces().isEmpty() ? null : c.pieces(), e.cost());
        }
    }

    /** Every kind, by name, the archived ones too. */
    @GET
    public Uni<List<EquipmentDto>> all() {
        return service.all().map(l -> l.stream().map(EquipmentDto::from).toList());
    }

    @GET
    @Path("{id}")
    public Uni<EquipmentDto> one(@RestPath UUID id) {
        return service.one(id).map(EquipmentDto::from);
    }

    /** Registers (201) or changes (200) a kind of equipment; its counts change by the lines of its history only. */
    @PUT
    @Path("{id}")
    @Consumes("application/json")
    public Uni<Response> describe(@RestPath UUID id, EquipmentInput input) {
        if (input == null) throw HttpProblem.badRequest("the equipment is required");
        return service.describe(id, new Described(input.name(), input.note(), input.archived(), input.labelled(), input.lifeYears(), input.maintenanceMonths()))
                .map(r -> Response.status(r.added() ? 201 : 200).entity(EquipmentDto.from(r.equipment())).build());
    }

    /** One nothing happened to (409 {@code EquipmentHasHistory}: archive it). */
    @DELETE
    @Path("{id}")
    public Uni<Void> remove(@RestPath UUID id) {
        return service.remove(id);
    }

    /** What happened to it, or to one of its pieces, the latest first. */
    @GET
    @Path("{id}/entries")
    public Uni<List<EntryDto>> history(@RestPath UUID id, @RestQuery Integer piece, @RestQuery @DefaultValue("100") int limit) {
        return service.history(id, piece, Math.clamp(limit, 1, MOST_LINES)).map(l -> l.stream().map(EntryDto::from).toList());
    }

    /** How often and where it was used between the days (default: the last 30, today included; at most {@value MOST_DAYS}). */
    @GET
    @Path("{id}/usage")
    public Uni<EquipmentPlanService.Usage> usage(@RestPath UUID id, @RestQuery LocalDate from, @RestQuery LocalDate to) {
        var end = to == null ? LocalDate.now() : to;
        var start = from == null ? end.minusDays(29) : from;
        if (end.isBefore(start) || end.isAfter(start.plusDays(MOST_DAYS))) throw HttpProblem.badRequest("'to' must be within %d days from 'from'".formatted(MOST_DAYS));
        return plan.usage(id, start, end);
    }

    /** Changes the counts, or notes a use; the equipment as it is then. */
    @POST
    @Path("{id}/entries")
    @Consumes("application/json")
    public Uni<EquipmentDto> change(@RestPath UUID id, EntryInput input) {
        if (input == null || input.quantity() == null || input.by() == null) throw HttpProblem.badRequest("the number and who does it are required");
        return service.change(id, input.change(), input.day(), input.by().toDomain(), input.note(), input.purchase()).map(EquipmentDto::from);
    }

    /** All of it was maintained: a line of its history. */
    @POST
    @Path("{id}/maintenance")
    @Consumes("application/json")
    public Uni<EquipmentDto> maintained(@RestPath UUID id, MaintenanceInput input) {
        if (input == null || input.by() == null) throw HttpProblem.badRequest("who does it is required");
        return service.maintained(id, input.day(), input.by().toDomain(), input.note(), input.cost()).map(EquipmentDto::from);
    }

    /** Tells when some of those of no known purchase were bought, and what one cost. */
    @POST
    @Path("{id}/purchases")
    @Consumes("application/json")
    public Uni<EquipmentDto> purchase(@RestPath UUID id, PurchaseInput input) {
        if (input == null || input.quantity() == null) throw HttpProblem.badRequest("the number is required");
        return service.purchase(id, input.quantity(), new Bought(input.bought(), input.price())).map(EquipmentDto::from);
    }

    /** Corrects the day some were bought, and what one cost; their number stays. */
    @PUT
    @Path("{id}/purchases/{purchase}")
    @Consumes("application/json")
    public Uni<EquipmentDto> correct(@RestPath UUID id, @RestPath UUID purchase, PurchaseInput input) {
        if (input == null || input.bought() == null) throw HttpProblem.badRequest("the day is required");
        return service.correct(id, purchase, new Bought(input.bought(), input.price())).map(EquipmentDto::from);
    }
}
