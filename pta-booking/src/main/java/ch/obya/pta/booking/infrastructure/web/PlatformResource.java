package ch.obya.pta.booking.infrastructure.web;

import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.repository.InstructorRepository;

/**
 * The platform's queries across businesses (no {@code X-PTA-Tenant}, like every path under {@code /platform/}): for the
 * coach workspace, where a coach coaches.
 */
@Path("/platform")
@Produces(MediaType.APPLICATION_JSON)
public class PlatformResource {

    /** @param business the business's slug; id and name: the coach as its instructor */
    public record Engagement(String business, UUID id, String name) {
    }

    @Inject
    InstructorRepository instructors;

    /** The businesses where the platform account is an instructor, by slug. */
    @GET
    @Path("/instructors")
    public Uni<List<Engagement>> instructors(@RestQuery String account) {
        if (account == null || account.isBlank()) throw new BadRequestException("account is required");
        return instructors.engagementsOf(account.strip()).map(list -> list.stream()
                .map(e -> new Engagement(e.business(), e.instructor().id().id(), e.instructor().name())).toList());
    }
}
