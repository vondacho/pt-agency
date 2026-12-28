package ch.obya.pta.training.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.ProgramService;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Program;

/** The business's training programmes ({@code X-PTA-Tenant}). */
@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class ProgramResource {

    /** What a coach writes; {@code customer} and {@code author} only when creating it. */
    public record ProgramInput(UUID customer, String title, String notes, Integer weeks, LocalDate start,
                               Program.Status status, List<Program.Session> sessions, String author) {
        Program toDraft() {
            return new Program(UUID.randomUUID(), customer, title, notes, weeks == null ? 4 : weeks, start, status,
                    sessions, author, Instant.now());
        }
    }

    /** A template bought by a customer: the order paying for it. */
    public record SoldInput(UUID customer, UUID order) {
    }

    public record CopyInput(UUID customer, String author) {
    }

    /** A programme with the exercises it names as the library has them now (a removed exercise is absent). */
    public record ProgramView(Program program, Map<UUID, Exercise> exercises) {
        static ProgramView of(ProgramService.Detailed d) {
            return new ProgramView(d.program(), d.exercises());
        }
    }

    @Inject
    ProgramService service;

    /** A client's programmes (newest first), or the templates, or all; of a status. */
    @GET
    @Path("/programs")
    public Uni<List<Program>> find(@RestQuery UUID customer, @RestQuery boolean templates, @RestQuery Program.Status status) {
        return service.find(customer, templates, status);
    }

    @GET
    @Path("/programs/{id}")
    public Uni<ProgramView> one(@RestPath UUID id) {
        return service.detailed(id).map(ProgramView::of);
    }

    @POST
    @Path("/programs")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "Created",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Program.class)))
    @APIResponse(responseCode = "400", description = "Not possible, e.g. assigned without an exercise",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Program> create(ProgramInput input) {
        if (input == null) throw new BadRequestException("The programme is required.");
        return service.create(input.toDraft(), input.author());
    }

    /** Changes it; assigning it to its client is setting its status to {@code ASSIGNED}. */
    @PUT
    @Path("/programs/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Program> change(@RestPath UUID id, ProgramInput input) {
        if (input == null) throw new BadRequestException("The programme is required.");
        return service.change(id, input.toDraft());
    }

    /** The customer's own copy of the template they bought, assigned to them (pta-invoicing, once paid). */
    @POST
    @Path("/programs/{id}/sold")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Program.class)))
    @APIResponse(responseCode = "422", description = "None of its exercises is left: refused for good, the payment is to be given back",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Program> sold(@RestPath UUID id, SoldInput input) {
        return service.sold(id, input == null ? null : input.customer(), input == null ? null : input.order());
    }

    /** A draft copy of it, for a client (none: another template). */
    @POST
    @Path("/programs/{id}/copy")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    @APIResponse(responseCode = "201", description = "Copied",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = Program.class)))
    public Uni<Program> copy(@RestPath UUID id, CopyInput input) {
        return service.copy(id, input == null ? null : input.customer(), input == null ? null : input.author());
    }

    @DELETE
    @Path("/programs/{id}")
    @ResponseStatus(204)
    public Uni<Void> remove(@RestPath UUID id) {
        return service.remove(id);
    }

    /** The programmes the client follows (assigned), with their exercises: what the client sees. */
    @GET
    @Path("/customers/{customer}/programs/followed")
    public Uni<List<ProgramView>> followed(@RestPath UUID customer) {
        return service.followedBy(customer).map(l -> l.stream().map(ProgramView::of).toList());
    }
}
