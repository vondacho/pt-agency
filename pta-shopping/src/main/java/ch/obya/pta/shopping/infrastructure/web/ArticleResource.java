package ch.obya.pta.shopping.infrastructure.web;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import org.jboss.resteasy.reactive.RestPath;
import ch.obya.pta.shopping.domain.vo.Content;
import java.util.UUID;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.MediaType;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;
import jakarta.ws.rs.*;

import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestQuery;

import io.quarkus.resteasy.reactive.links.InjectRestLinks;
import io.quarkus.resteasy.reactive.links.RestLink;
import io.quarkus.resteasy.reactive.links.RestLinkType;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.shopping.application.ArticleService;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;

@Produces({"application/json", "application/problem+json"})
@Path("/articles")
public class ArticleResource {

    @Inject
    ArticleService service;
    @Inject
    ArticleRepository repository;

    /**
     * Lists articles, optionally filtered (filters combine):
     * <ul>
     *     <li>by name: {@code ?name=eq:Unlimited pass} or {@code ?name=like:%pass%}</li>
     *     <li>by kind, i.e. profile tags (any of them): {@code ?tag=SUBSCRIPTION&tag=PASS}</li>
     *     <li>to the articles on sale today: {@code ?onSale=true}</li>
     * </ul>
     */
    @GET
    public Uni<List<ArticleDto>> list(@RestQuery List<String> name, @RestQuery List<String> tag, @RestQuery boolean onSale) {
        Uni<List<Article>> byName = name.isEmpty() ? null
                : repository.findByCriteria(Map.of("name", AttributeFilter.from(name, Name::new)));
        Uni<List<Article>> byTag = tag.isEmpty() ? null
                : repository.findAllInTags(tag.stream().map(Tag::new).toArray(Tag[]::new));
        Uni<List<Article>> articles;
        if (byName != null && byTag != null) {
            articles = byName.flatMap(named -> byTag.map(tagged -> tagged.stream()
                    .filter(a -> named.stream().anyMatch(n -> n.id().equals(a.id())))
                    .toList()));
        } else if (byName != null) {
            articles = byName;
        } else if (byTag != null) {
            articles = byTag;
        } else {
            articles = repository.findAll();
        }
        var today = LocalDate.now();
        return articles.map(list -> list.stream()
                .filter(a -> !onSale || a.state().validity().includes(today))
                .map(ArticleDto::from)
                .toList());
    }

    @InjectRestLinks(RestLinkType.INSTANCE)
    @RestLink(rel = "self")
    @GET
    @Path("{id}")
    @APIResponse(responseCode = "200", description = "OK",
            content = @org.eclipse.microprofile.openapi.annotations.media.Content(mediaType = "application/json", schema = @Schema(implementation = ArticleDto.class)))
    @APIResponse(responseCode = "404", description = "No such article in this business",
            content = @org.eclipse.microprofile.openapi.annotations.media.Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<ArticleDto> get(ArticleId id) {
        return service.findOne(id).map(ArticleDto::from);
    }

    /** What another business offers this one: never where its files and videos are, only their titles ({@code holds}). */
    public record OfferDto(java.util.UUID id, String seller, String name, String description, java.util.Map<String, ch.obya.pta.shopping.domain.vo.Translation> translations,
                           boolean digital, double price, boolean soldOut, List<String> holds) {
        static OfferDto from(ch.obya.pta.shopping.domain.repository.ArticleRepository.Offered o) {
            var s = o.article().state();
            return new OfferDto(o.article().id().id(), o.seller(), s.name().content(), s.description().content(), s.translations(),
                    s.profile().contains(Tag.Default.DIGITAL.toTag()), s.market().businessPrice(), s.soldOut(),
                    s.contents().stream().map(Content::title).toList());
        }
    }

    /** The products and digital products the other businesses offer to businesses, on sale today, by name. */
    @GET
    @Path("offers")
    public Uni<List<OfferDto>> offers() {
        return service.offers().map(l -> l.stream().map(OfferDto::from).toList());
    }

    /**
     * Subscription and pass articles which give access to the given article.
     */
    @GET
    @Path("/{id}/subscriptions")
    @APIResponse(responseCode = "200", description = "OK",
            content = @org.eclipse.microprofile.openapi.annotations.media.Content(mediaType = "application/json", schema = @Schema(type = SchemaType.ARRAY, implementation = ArticleId.class)))
    @APIResponse(responseCode = "404", description = "No such article in this business",
            content = @org.eclipse.microprofile.openapi.annotations.media.Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<List<ArticleId>> eligibleSubscriptionsFor(ArticleId id) {
        return service.eligibleSubscriptionsFor(id);
    }

    @ResponseStatus(201)
    @POST
    public Uni<ArticleId> create(ArticleDto input) {
        return service.create(
                input.name(),
                input.description(),
                input.validity(),
                input.profile(),
                input.grants(),
                input.quota(),
                input.price(),
                input.course(),
                input.appointment(),
                input.program(),
                input.soldOut(),
                input.pack(),
                input.market(),
                input.translations());
    }

    @ResponseStatus(204)
    @PUT
    @Path("/{id}")
    public Uni<Void> modify(ArticleId id, ArticleDto input) {
        return service.modify(id, article -> article
                .rename(input.name(), input.description())
                .translate(input.translations())
                .price(input.price())
                .sellDuring(input.validity())
                .reallocate(input.quota())
                .tag(input.profile(), input.grants())
                .describe(input.course())
                .offer(input.appointment())
                .sells(input.program())
                .soldOut(input.soldOut())
                .sellsPack(input.pack())
                .market(input.market()));
    }

    @ResponseStatus(204)
    @PATCH
    @Path("/{id}")
    public Uni<Void> modify(ArticleId id,
                            @RestQuery Name name,
                            @RestQuery Text description,
                            @RestQuery Price price,
                            @RestQuery LocalDate validFrom,
                            @RestQuery LocalDate validTo,
                            @RestQuery Quota quota,
                            @RestQuery String profile,
                            @RestQuery String grants) {
        return service.modify(id, article -> {
            if (name != null || description != null) article.rename(name, description);
            if (price != null) article.price(price);
            if (validFrom != null) article.openOn(validFrom);
            if (validTo != null) article.closeOn(validTo);
            if (quota != null) article.reallocate(quota);
            if (profile != null || grants != null) article.tag(
                    profile != null ? Tag.fromMany(profile) : null,
                    grants != null ? Tag.fromMany(grants) : null);
        });
    }

    @ResponseStatus(204)
    @PUT
    @Path("/{id}/naming")
    public Uni<Void> rename(ArticleId id, @RestQuery Name name, @RestQuery Text description) {
        return service.modify(id, article -> article.rename(name, description));
    }

    public record NewLink(String title, String url) {
    }

    /** Adds a file to a digital product (the request's body, at most 25 MB; its type is told by its first bytes). */
    @ResponseStatus(201)
    @POST
    @Path("/{id}/contents/files")
    @Consumes(MediaType.WILDCARD)
    public Uni<Content> addFile(ArticleId id, @RestQuery String name, @RestQuery String title, byte[] bytes) {
        return service.addFile(id, title, name, bytes);
    }

    /** Adds a link to a video hosted elsewhere to a digital product. */
    @ResponseStatus(201)
    @POST
    @Path("/{id}/contents/links")
    public Uni<Content> addLink(ArticleId id, NewLink link) {
        return service.addLink(id, link == null ? null : link.title(), link == null ? null : link.url());
    }

    @GET
    @Path("/{id}/contents/{content}")
    @Produces(MediaType.WILDCARD)
    public Uni<Response> file(ArticleId id, @RestPath UUID content) {
        return service.file(id, content).map(f -> Response.ok(f.bytes(), f.content().contentType())
                .header("X-Content-Type-Options", "nosniff").build());
    }

    @ResponseStatus(204)
    @DELETE
    @Path("/{id}/contents/{content}")
    public Uni<Void> removeContent(ArticleId id, @RestPath UUID content) {
        return service.removeContent(id, content);
    }

    @ResponseStatus(204)
    @DELETE
    @Path("{id}")
    public Uni<Void> remove(ArticleId id, @RestQuery Boolean force) {
        return service.remove(id, force != null && force);
    }
}
