package ch.obya.pta.invoicing.infrastructure.external;

import java.util.Map;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.invoicing.application.Catalogue;
import ch.obya.pta.invoicing.domain.InvoicingProblem;

/** Articles and prices, as held by pta-shopping. */
@ApplicationScoped
public class ShoppingCatalogueAdapter implements Catalogue {

    /** The part of pta-shopping's article representation needed here. */
    public record ArticleView(Ref id, Content name, Validity validity, Price price, Set<Tag> profile, Appointment appointment,
                              UUID program, Boolean soldOut, UUID pack, java.util.List<Map<String, Object>> contents, Market market) {
    }

    /** To whom it is offered; absent from an older pta-shopping: to customers. */
    public record Market(boolean clients, Double businessPrice) {
    }

    public record Appointment(java.util.List<FormatPrice> formats) {
    }

    public record FormatPrice(String format, double price) {
    }

    public record Ref(UUID id) {
    }

    public record Content(String content) {
    }

    public record Validity(LocalDate from, LocalDate to) {
    }

    public record Price(Double value) {
    }

    public record Tag(String name) {
    }

    @Path("/articles")
    @org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
    @RegisterRestClient(configKey = "shopping")
    @RegisterProvider(CallerSignature.class)
    public interface ShoppingClient {
        @GET
        @Path("/{id}")
        Uni<ArticleView> article(@RestPath UUID id);
    }

    @RestClient
    ShoppingClient client;

    @Override
    public Uni<Article> article(UUID id) {
        return client.article(id)
                .map(a -> new Article(id, a.name().content(), a.price() == null ? null : a.price().value(), offered(a),
                        a.appointment() == null || !onSale(a) ? java.util.Map.of() : a.appointment().formats().stream()
                                .collect(java.util.stream.Collectors.toMap(FormatPrice::format, FormatPrice::price)),
                        isProgram(a) ? a.program() : null, isProduct(a), Boolean.TRUE.equals(a.soldOut()),
                        isPack(a) ? a.pack() : null, isDigital(a), a.contents() == null || a.contents().isEmpty(),
                        a.market() != null && onSale(a) && (isProduct(a) || isDigital(a)) ? a.market().businessPrice() : null))
                .onFailure().transform(f -> f instanceof WebApplicationException wae && wae.getResponse().getStatus() == 404
                        ? InvoicingProblem.UnknownArticle.toException(id).get()
                        : InvoicingProblem.ServiceUnavailable.toException("pta-shopping", f.getMessage()).get());
    }

    /** A subscription, a pass, a programme, a pack of exercises or a product, on sale today. */
    private static boolean offered(ArticleView article) {
        var kind = article.profile() != null
                && (article.profile().contains(new Tag("SUBSCRIPTION")) || article.profile().contains(new Tag("PASS")) || isProgram(article)
                || isPack(article) || isDigital(article) || isProduct(article));
        return kind && onSale(article) && (article.market() == null || article.market().clients());
    }

    /** A programme: one of the business's templates, the customer's own once bought. */
    private static boolean isProgram(ArticleView article) {
        return article.profile() != null && article.profile().contains(new Tag("PROGRAM")) && article.program() != null;
    }

    /** A pack of exercises (one of the business's, pta-training's): the customer opens it in their account. */
    private static boolean isPack(ArticleView article) {
        return article.profile() != null && article.profile().contains(new Tag("EXERCISES")) && article.pack() != null;
    }

    /** A digital product: files and links, opened in the customer's account. */
    private static boolean isDigital(ArticleView article) {
        return article.profile() != null && article.profile().contains(new Tag("DIGITAL"));
    }

    /** A physical product: paid online, collected at the studio. */
    private static boolean isProduct(ArticleView article) {
        return article.profile() != null && article.profile().contains(new Tag("PRODUCT"));
    }

    private static boolean onSale(ArticleView article) {
        var today = LocalDate.now();
        var validity = article.validity();
        var onSale = validity == null || ((validity.from() == null || !today.isBefore(validity.from()))
                && (validity.to() == null || !today.isAfter(validity.to())));
        return onSale;
    }
}
