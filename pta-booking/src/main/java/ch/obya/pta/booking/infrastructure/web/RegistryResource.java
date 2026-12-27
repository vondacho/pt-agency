package ch.obya.pta.booking.infrastructure.web;

import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.EquipmentService;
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
