package ch.obya.pta.backoffice.shop;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.backoffice.Problems;

/** The shop's articles: list, read, create, change, close or remove. */
@Path("/articles")
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
public class ArticleResource {

    static final String UNAVAILABLE = "The articles are temporarily unavailable.";

    /** The tags pta-shopping knows, to choose from in the forms; others may be typed. */
    static final List<String> KNOWN_TAGS = List.of(
            "SESSION", "COURSE", "PERSONAL_TRAINING", "SUBSCRIPTION", "PASS",
            "ONE_YEAR", "THREE_MONTHS", "TWO_MONTHS", "ONE_MONTH", "ONE_WEEK", "ONE_DAY", "ONE_SESSION",
            "DRINK", "SNACK", "MASS_GAINER", "WELLNESS", "SAUNA", "HAMMAM", "SWIMMING", "MASSAGE", "FREE", "CHARGEABLE",
            "PROGRAM");

    @RestClient
    ShoppingClient shopping;

    @RestClient
    ch.obya.pta.backoffice.marketplace.TrainingClient training;

    /** A template a programme article may sell. */
    public record Template(UUID id, String title, Integer weeks) {
    }

    /** Articles by name; with {@code tag}, those of these kinds (any of them). */
    @GET
    public Uni<List<ArticleView>> list(@RestQuery List<String> tag) {
        var today = LocalDate.now();
        return shopping.articles(tag)
                .map(list -> list.stream().map(a -> ArticleView.from(a, today))
                        .sorted(Comparator.comparing(ArticleView::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                        .toList())
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @GET
    @Path("/tags")
    public List<String> tags() {
        return KNOWN_TAGS;
    }

    /** The business's programme templates (pta-training's), for a programme article to sell. */
    @GET
    @Path("/programs")
    public Uni<List<Template>> templates() {
        return training.programs(true)
                .map(list -> list.stream().map(p -> new Template(UUID.fromString(String.valueOf(p.get("id"))),
                                String.valueOf(p.get("title")), p.get("weeks") instanceof Number n ? n.intValue() : null))
                        .sorted(Comparator.comparing(Template::title, String.CASE_INSENSITIVE_ORDER)).toList())
                .onFailure().transform(f -> Problems.relay(f, "The programmes are temporarily unavailable."));
    }

    @GET
    @Path("/{id}")
    public Uni<ArticleView> get(@RestPath UUID id) {
        return shopping.article(id).map(a -> ArticleView.from(a, LocalDate.now()))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<ArticleView> create(ArticleView input) {
        return shopping.create(required(input).toArticle())
                .flatMap(ref -> shopping.article(ref.id()))
                .map(a -> ArticleView.from(a, LocalDate.now()))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<ArticleView> replace(@RestPath UUID id, ArticleView input) {
        return shopping.replace(id, required(input).toArticle())
                .flatMap(done -> shopping.article(id))
                .map(a -> ArticleView.from(a, LocalDate.now()))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    /** Closes the article (no longer on sale, kept for the subscriptions holding it); {@code force}: removes it. */
    @DELETE
    @Path("/{id}")
    @ResponseStatus(204)
    public Uni<Void> remove(@RestPath UUID id, @RestQuery boolean force) {
        return shopping.remove(id, force).onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    private static ArticleView required(ArticleView input) {
        if (input == null || input.name() == null || input.name().isBlank() || input.description() == null
                || input.description().isBlank() || input.validFrom() == null || input.price() == null) {
            throw Problems.problem(400, "Name, description, first day on sale and price are required.");
        }
        if (input.price() < 0) {
            throw Problems.problem(400, "The price cannot be negative.");
        }
        if (input.validTo() != null && input.validTo().isBefore(input.validFrom())) {
            throw Problems.problem(400, "The last day on sale cannot be before the first one.");
        }
        return input;
    }
}
