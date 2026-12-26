package ch.obya.pta.booking.infrastructure.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.RatingRepository;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Ratings;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.infrastructure.web.HttpProblem;

/** The staff's ratings of the instructors. For the back office only: the other portals never relay these. */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class RatingResource {

    @Inject
    InstructorRepository instructors;

    @Inject
    RatingRepository ratings;

    /** @param scores article id → 1 to 5; an article left out is not rated */
    public record RatingsDto(UUID instructor, Map<UUID, Integer> scores) {

        static RatingsDto from(Ratings ratings) {
            var scores = new HashMap<UUID, Integer>();
            ratings.scores().forEach((article, score) -> scores.put(article.id(), score));
            return new RatingsDto(ratings.instructor().id(), scores);
        }
    }

    public record RatingsInput(Map<UUID, Integer> scores) {
    }

    /** The current ratings, of the instructors rated once at least. */
    @GET
    @Path("ratings")
    public Uni<List<RatingsDto>> ratings() {
        return ratings.findAll().map(l -> l.stream().map(RatingsDto::from).toList());
    }

    /** Replaces the instructor's ratings. */
    @PUT
    @Path("instructors/{id}/ratings")
    @Consumes("application/json")
    public Uni<RatingsDto> rate(@RestPath UUID id, RatingsInput input) {
        if (input == null || input.scores() == null) {
            return Uni.createFrom().failure(HttpProblem.badRequest("the scores are required"));
        }
        var instructor = new InstructorId(id);
        return instructors.findOne(instructor)
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Instructor", id))
                .map(known -> {
                    var scores = new HashMap<ArticleId, Integer>();
                    input.scores().forEach((article, score) -> scores.put(new ArticleId(article), score));
                    return new Ratings(instructor, scores);
                })
                .call(ratings::save)
                .map(RatingsDto::from);
    }
}
