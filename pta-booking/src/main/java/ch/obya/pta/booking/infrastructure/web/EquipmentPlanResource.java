package ch.obya.pta.booking.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.jboss.resteasy.reactive.ResponseStatus;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.EquipmentPlanService;
import ch.obya.pta.booking.application.EquipmentPlanService.Shortage;
import ch.obya.pta.booking.application.EquipmentService;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.EquipmentNeeds;
import ch.obya.pta.booking.domain.vo.EquipmentReport;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.infrastructure.web.EquipmentResource.ByDto;
import ch.obya.pta.booking.infrastructure.web.EquipmentResource.EntryInput;
import ch.obya.pta.booking.infrastructure.web.EquipmentResource.WorthDto;
import ch.obya.pta.common.infrastructure.web.HttpProblem;

/** What the classes need of the equipment, what their sessions will lack, and what coaches found damaged or missing. */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class EquipmentPlanResource {

    private static final int DEFAULT_DAYS = 14;
    private static final int MOST_DAYS = 42;

    @Inject
    EquipmentPlanService plan;

    @Inject
    EquipmentService service;

    public record NeedDto(UUID equipment, Integer quantity, EquipmentNeeds.Per per) {
    }

    public record NeedsDto(UUID article, List<NeedDto> needs) {
        static NeedsDto from(EquipmentNeeds n) {
            return new NeedsDto(n.article().id(), n.needs().stream().map(x -> new NeedDto(x.equipment(), x.quantity(), x.per())).toList());
        }
    }

    public record NeedsInput(List<NeedDto> needs) {
    }

    public record NeededDto(UUID equipment, String name, int quantity) {
    }

    /** @param missing so many short at its worst moment, if the sessions are full */
    public record ShortageDto(UUID session, String title, LocalDate day, LocalTime start, UUID equipment, String name, int missing) {
        static ShortageDto from(Shortage s) {
            var slot = s.session().state().slot();
            return new ShortageDto(s.session().id().id(), s.session().state().title(), slot.dow(), slot.start(), s.equipment().id(), s.equipment().name(), s.missing());
        }
    }

    public record ReportInput(UUID equipment, UUID session, EquipmentReport.Problem problem, Integer quantity, String note, ByDto by) {
    }

    /** @param venue the session's; null: none of the business's, {@code venueName} then tells its place */
    public record ReportDto(UUID id, UUID equipment, UUID session, String title, LocalDate day, UUID venue, String venueName,
                            EquipmentReport.Problem problem, int quantity, String note, ByDto by, Instant at, EquipmentReport.Outcome outcome) {
        static ReportDto from(EquipmentReport r) {
            return new ReportDto(r.id(), r.equipment(), r.use().session(), r.use().title(), r.day(), r.place(), r.placeName(), r.problem(), r.quantity(),
                    r.note(), new ByDto(r.by().role(), r.by().id(), r.by().name()), r.at(), r.settled() == null ? null : r.settled().outcome());
        }
    }

    /** @param change to the counts: a change of health, or some removed; null: nothing was wrong */
    public record SettlementInput(EntryInput change, ByDto by) {
    }

    /** Of the classes that need some. */
    @GET
    @Path("equipment-needs")
    public Uni<List<NeedsDto>> needs() {
        return plan.needs().map(l -> l.stream().map(NeedsDto::from).toList());
    }

    /** Replaces what each session of a class needs; none: it needs nothing. */
    @PUT
    @Path("equipment-needs/{article}")
    @Consumes("application/json")
    public Uni<NeedsDto> need(@RestPath UUID article, NeedsInput input) {
        if (input == null || input.needs() == null || input.needs().stream().anyMatch(n -> n == null || n.quantity() == null)) {
            throw HttpProblem.badRequest("what is needed, and how many, is required");
        }
        var now = LocalDateTime.now();
        return plan.need(new EquipmentNeeds(new ArticleId(article), input.needs().stream()
                .map(n -> new EquipmentNeeds.Need(n.equipment(), n.quantity(), n.per(), now)).toList())).map(NeedsDto::from);
    }

    /** What a session needs for those who booked it. */
    @GET
    @Path("equipment-needs/sessions/{session}")
    public Uni<List<NeededDto>> forSession(@RestPath UUID session) {
        return plan.forSession(new SessionId(session))
                .map(l -> l.stream().map(n -> new NeededDto(n.equipment().id(), n.equipment().name(), n.quantity())).toList());
    }

    /** What the sessions to come will lack, if they are full, between the days (default: the coming {@value DEFAULT_DAYS}). */
    @GET
    @Path("equipment-shortages")
    public Uni<List<ShortageDto>> shortages(@RestQuery LocalDate from, @RestQuery LocalDate to) {
        var start = from == null ? LocalDate.now() : from;
        var end = to == null ? start.plusDays(DEFAULT_DAYS - 1) : to;
        if (end.isBefore(start) || end.isAfter(start.plusDays(MOST_DAYS))) {
            throw HttpProblem.badRequest("'to' must be within %d days from 'from'".formatted(MOST_DAYS));
        }
        return plan.shortages(start, end).map(l -> l.stream().map(ShortageDto::from).toList());
    }

    /** What there is cost and is worth on the day (default: today), kind by kind; those of nothing left aside. */
    @GET
    @Path("equipment-value")
    public Uni<List<WorthDto>> value(@RestQuery LocalDate on) {
        var day = on == null ? LocalDate.now() : on;
        return service.all().map(l -> l.stream().filter(e -> e.total() > 0).map(e -> {
            var worth = e.worth(day);
            return new WorthDto(e.id(), worth.paid(), worth.value(), worth.unpriced());
        }).toList());
    }

    /** Those not settled yet, the oldest first. */
    @GET
    @Path("equipment-reports")
    public Uni<List<ReportDto>> reports() {
        return service.openReports().map(l -> l.stream().map(ReportDto::from).toList());
    }

    /** Damaged or missing in a session; the portal checks that it is the coach's. */
    @POST
    @Path("equipment-reports")
    @Consumes("application/json")
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "Reported",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReportDto.class)))
    public Uni<ReportDto> report(ReportInput input) {
        if (input == null || input.equipment() == null || input.session() == null || input.quantity() == null || input.by() == null) {
            throw HttpProblem.badRequest("the equipment, the session, the number and who says it are required");
        }
        return service.report(input.equipment(), input.session(), input.problem(), input.quantity(), input.note(), input.by().toDomain()).map(ReportDto::from);
    }

    /** Settles a report, once (409 {@code EquipmentReportSettled}), with the change of the counts it leads to. */
    @POST
    @Path("equipment-reports/{id}/settlement")
    @Consumes("application/json")
    public Uni<ReportDto> settle(@RestPath UUID id, SettlementInput input) {
        if (input == null || input.by() == null || input.change() != null && input.change().quantity() == null) {
            throw HttpProblem.badRequest("the number and who does it are required");
        }
        var change = input.change();
        return service.settle(id, change == null ? null : change.change(), input.by().toDomain(), change == null ? null : change.note()).map(ReportDto::from);
    }
}
