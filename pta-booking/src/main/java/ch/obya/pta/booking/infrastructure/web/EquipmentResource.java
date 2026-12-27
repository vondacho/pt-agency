package ch.obya.pta.booking.infrastructure.web;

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

    public record EquipmentDto(UUID id, String name, String note, boolean archived, List<StockDto> stock) {
        static EquipmentDto from(Equipment e) {
            return new EquipmentDto(e.id(), e.name(), e.note(), e.archived(), e.stock().entrySet().stream()
                    .map(s -> new StockDto(s.getKey().place(), s.getKey().health(), s.getValue()))
                    .sorted(Comparator.comparing((StockDto s) -> s.venue() == null ? "" : s.venue().toString()).thenComparing(StockDto::health))
                    .toList());
        }
    }

    public record EquipmentInput(String name, String note, boolean archived) {
    }

    public record ByDto(EquipmentEntry.Role role, String id, String name) {
        EquipmentEntry.By toDomain() {
            return new EquipmentEntry.By(role, id, name);
        }
    }

    /**
     * @param quantity how many; for {@code COUNTED}, how many there are
     * @param day      for {@code USED}: when, today or before (default: today)
     */
    public record EntryInput(EquipmentChange.Kind kind, UUID venue, Health health, Integer quantity, UUID toVenue, Health toHealth,
                             EquipmentChange.Reason reason, LocalDate day, String note, ByDto by) {
        EquipmentChange change() {
            return new EquipmentChange(kind, venue, health, quantity, toVenue, toHealth, reason);
        }
    }

    /** @param before for {@code COUNTED}: how many were known; {@code by}: null when the application did it; {@code session}: used in, of the class {@code article} */
    public record EntryDto(UUID id, Instant at, LocalDate day, ByDto by, EquipmentChange.Kind kind, UUID venue, String venueName, Health health,
                           int quantity, UUID toVenue, String toVenueName, Health toHealth, EquipmentChange.Reason reason, Integer before,
                           String note, UUID session, UUID article, String title) {
        static EntryDto from(EquipmentEntry e) {
            var c = e.change();
            return new EntryDto(e.id(), e.at(), e.day(), e.by() == null ? null : new ByDto(e.by().role(), e.by().id(), e.by().name()),
                    c.kind(), c.place(), e.placeName(), c.health(), c.quantity(), c.toPlace(), e.toPlaceName(), c.toHealth(), c.reason(),
                    e.before(), e.note(),
                    e.use() == null ? null : e.use().session(), e.use() == null ? null : e.use().article(), e.use() == null ? null : e.use().title());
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
        return service.describe(id, input.name(), input.note(), input.archived())
                .map(r -> Response.status(r.added() ? 201 : 200).entity(EquipmentDto.from(r.equipment())).build());
    }

    /** One nothing happened to (409 {@code EquipmentHasHistory}: archive it). */
    @DELETE
    @Path("{id}")
    public Uni<Void> remove(@RestPath UUID id) {
        return service.remove(id);
    }

    /** What happened to it, the latest first. */
    @GET
    @Path("{id}/entries")
    public Uni<List<EntryDto>> history(@RestPath UUID id, @RestQuery @DefaultValue("100") int limit) {
        return service.history(id, Math.clamp(limit, 1, MOST_LINES)).map(l -> l.stream().map(EntryDto::from).toList());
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
        return service.change(id, input.change(), input.day(), input.by().toDomain(), input.note()).map(EquipmentDto::from);
    }
}
