package ch.obya.pta.customer.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.RewardService;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.vo.RewardSettings;

/**
 * What clients get for the new clients they bring. Internal API: who decides or sees them is the portals' to check, and
 * that a client is never told who the friend is.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class RewardResource {

    /**
     * @param article      the session chosen, or the subscription or pass
     * @param chooseBefore until when a session may be chosen; none for others
     * @param sessions     the session articles to choose from, while it is to be chosen
     * @param friendName   the new client: for who works for the business only
     */
    public record RewardDto(UUID id, Reward.Source source, Reward.Kind kind, UUID article, String articleName, int amount,
                            Instant earnedAt, Reward.State state, Instant chooseBefore, List<UUID> sessions, LocalDate from,
                            LocalDate to, UUID client, String clientName, UUID friend, String friendName) {
        static RewardDto from(RewardService.Followed f) {
            var r = f.reward();
            return new RewardDto(r.id(), r.source(), r.kind(), r.article(), r.articleName(), r.amount(), r.earnedAt(), r.state(Instant.now()),
                    r.kind() == Reward.Kind.SESSION ? r.chooseBefore() : null, f.sessions(), r.from(), r.to(), r.client(), name(f.client()),
                    r.friend(), name(f.friend()));
        }

        private static String name(Customer customer) {
            if (customer == null) return null;
            var person = customer.state().person();
            return person.firstName().content() + " " + person.lastName().content();
        }
    }

    public record Choice(UUID client, UUID session) {
    }

    @Inject
    RewardService service;

    @GET
    @Path("reward-settings")
    public Uni<RewardSettings> settings() {
        return service.settings();
    }

    @PUT
    @Path("reward-settings")
    public Uni<RewardSettings> decide(RewardSettings input) {
        if (input == null) throw new BadRequestException("forInvitations and forGifts are required");
        return service.decide(input);
    }

    /** The rewards, the latest first; {@code client}: only theirs. */
    @GET
    @Path("rewards")
    public Uni<List<RewardDto>> earned(@RestQuery UUID client) {
        return service.earned(client).map(l -> l.stream().map(RewardDto::from).toList());
    }

    /** The client chooses their free session: they have a pass for it, valid one month (204). */
    @POST
    @Path("rewards/{id}/choice")
    @APIResponse(responseCode = "204", description = "Theirs")
    @APIResponse(responseCode = "409", description = "Chosen already, or a free pass for this session is held",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Void> choose(@RestPath UUID id, Choice input) {
        if (input == null || input.client() == null || input.session() == null) throw new BadRequestException("client and session are required");
        return service.choose(id, input.client(), input.session()).replaceWithVoid();
    }
}
