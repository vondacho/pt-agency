package ch.obya.pta.booking.infrastructure.web;

import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.EquipmentService;
import ch.obya.pta.booking.application.TeamService;
import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.RatingRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;
import ch.obya.pta.common.domain.util.CommonProblem;

/**
 * Instructors and venues of the business, alphabetically; registered, changed and removed by id (the business's staff,
 * or a demo's scripts). An instructor may name the coach's platform account, one instructor per account in a business.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class RegistryResource {

    @Inject
    InstructorRepository instructors;

    @Inject
    VenueRepository venues;

    @Inject
    RatingRepository ratings;

    @Inject
    EquipmentService equipment;

    @Inject
    TeamService team;

    @GET
    @Path("instructors")
    public Uni<java.util.List<SessionDetailsDto.InstructorDto>> instructors(@org.jboss.resteasy.reactive.RestQuery String account) {
        if (account != null && !account.isBlank()) {
            // the instructor a coach's platform account is in this business: none, or one
            return instructors.findByAccount(account.strip()).map(i -> i == null ? java.util.List.<SessionDetailsDto.InstructorDto>of()
                    : java.util.List.of(SessionDetailsDto.InstructorDto.from(i)));
        }
        return instructors.findAll().map(l -> l.stream().map(SessionDetailsDto.InstructorDto::from)
                .sorted(java.util.Comparator.comparing(SessionDetailsDto.InstructorDto::name)).toList());
    }

    @GET
    @Path("venues")
    public Uni<java.util.List<SessionDetailsDto.VenueDto>> venues() {
        return venues.findAllVenues().map(l -> l.stream().map(SessionDetailsDto.VenueDto::from)
                .sorted(java.util.Comparator.comparing(SessionDetailsDto.VenueDto::name)).toList());
    }

    /** @param account the coach's platform account; none: they cannot sign in for this business yet */
    public record MemberDto(UUID id, String name, String account) {
    }

    /** The instructors with their platform account: for the owner's back office only. */
    @GET
    @Path("instructors/accounts")
    public Uni<java.util.List<MemberDto>> accounts() {
        return instructors.members().map(l -> l.stream().map(m -> new MemberDto(m.instructor().id().id(), m.instructor().name(), m.account())).toList());
    }

    /** @param instructor who they are here already, without an account; none: someone new, or coming back */
    public record EngagementInput(String name, String account, UUID instructor) {
    }

    /** The platform account starts coaching for the business (201); 200 when it does already, and nothing changes. */
    @POST
    @Path("instructors")
    @Consumes("application/json")
    @APIResponseSchema(value = SessionDetailsDto.InstructorDto.class, responseCode = "201", responseDescription = "They start")
    @APIResponse(responseCode = "200", description = "They work here already",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = SessionDetailsDto.InstructorDto.class)))
    public Uni<Response> engage(EngagementInput input) {
        if (input == null || input.name() == null || input.name().isBlank() || input.account() == null || input.account().isBlank()) {
            return Uni.createFrom().failure(ch.obya.pta.common.infrastructure.web.HttpProblem.badRequest("name and account are required"));
        }
        return team.engage(input.name().strip(), input.account().strip(), input.instructor() == null ? null : new InstructorId(input.instructor()))
                .map(e -> Response.status(e.started() ? 201 : 200).entity(SessionDetailsDto.InstructorDto.from(e.instructor())).build());
    }

    /** @param sessions how many sessions to come have, or would have, nobody to lead them */
    public record DepartureDto(int sessions) {
    }

    /** What the instructor's departure would leave. */
    @GET
    @Path("instructors/{id}/departure")
    public Uni<DepartureDto> departure(@RestPath UUID id) {
        return team.comingOf(new InstructorId(id)).map(DepartureDto::new);
    }

    /**
     * The instructor no longer works for the business. Their sessions to come stay planned without an instructor;
     * those of the past keep their name.
     */
    @POST
    @Path("instructors/{id}/departure")
    @APIResponseSchema(value = DepartureDto.class, responseCode = "200")
    public Uni<DepartureDto> leave(@RestPath UUID id) {
        return team.leave(new InstructorId(id)).map(DepartureDto::new);
    }

    @GET
    @Path("instructors/{id}")
    public Uni<SessionDetailsDto.InstructorDto> instructor(@RestPath UUID id) {
        return instructors.findOne(new InstructorId(id))
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Instructor", id))
                .map(SessionDetailsDto.InstructorDto::from);
    }

    @GET
    @Path("venues/{id}")
    public Uni<SessionDetailsDto.VenueDto> venue(@RestPath UUID id) {
        return venues.findOne(new VenueId(id))
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Venue", id))
                .map(SessionDetailsDto.VenueDto::from);
    }

    /** What an instructor is registered with: {@code account} the coach's platform account (the identity provider's subject). */
    public record InstructorInput(String name, String bio, String account) {
    }

    public record VenueInput(String name, String address, String accessNotes, String mapUrl,
                             SessionDetailsDto.PositionDto position, String country) {
    }

    /** Registers (201) or changes (200) the instructor; 409 when another instructor of the business is the account. */
    @PUT
    @Path("instructors/{id}")
    @Consumes("application/json")
    public Uni<Response> saveInstructor(@RestPath UUID id, InstructorInput input) {
        var instructor = new Instructor(new InstructorId(id), input == null ? null : input.name(), input == null ? null : input.bio());
        var account = input.account() == null || input.account().isBlank() ? null : input.account().strip();
        var taken = account == null ? Uni.createFrom().<Instructor>nullItem() : instructors.findByAccount(account);
        return taken.flatMap(other -> {
            if (other != null && !other.id().equals(instructor.id())) {
                return Uni.createFrom().failure(BookingProblem.AccountTaken.toException(other.id().id(), account).get());
            }
            return instructors.findOne(instructor.id()).flatMap(before -> instructors.save(instructor, account)
                    .replaceWith(Response.status(before == null ? 201 : 200).entity(SessionDetailsDto.InstructorDto.from(instructor)).build()));
        });
    }

    @DELETE
    @Path("instructors/{id}")
    public Uni<Response> removeInstructor(@RestPath UUID id) {
        // with what staff think of them
        return instructors.remove(new InstructorId(id)).call(removed -> removed ? ratings.remove(new InstructorId(id)) : Uni.createFrom().voidItem()).map(removed -> Response.status(removed ? 204 : 404).build());
    }

    /** Registers (201) or changes (200) the venue. */
    @PUT
    @Path("venues/{id}")
    @Consumes("application/json")
    public Uni<Response> saveVenue(@RestPath UUID id, VenueInput input) {
        var venue = input == null ? new Venue(new VenueId(id), null, null, null, null, null, null)
                : new Venue(new VenueId(id), input.name(), input.address(), input.accessNotes(), input.mapUrl(),
                        input.position() == null ? null : input.position().toDomain(), input.country());
        return venues.findOne(venue.id()).flatMap(before -> venues.save(venue)
                .replaceWith(Response.status(before == null ? 201 : 200).entity(SessionDetailsDto.VenueDto.from(venue)).build()));
    }

    /** The equipment kept there has no fixed place any more. */
    @DELETE
    @Path("venues/{id}")
    public Uni<Response> removeVenue(@RestPath UUID id) {
        var venue = new VenueId(id);
        // the equipment even if the venue is gone already: what a failure left is done when asked again
        return venues.findOne(venue).flatMap(known -> venues.remove(venue)
                .call(removed -> equipment.leave(venue, known == null ? null : known.name()))).map(removed -> Response.status(removed ? 204 : 404).build());
    }
}
