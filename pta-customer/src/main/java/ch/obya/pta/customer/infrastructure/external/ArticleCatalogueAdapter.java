package ch.obya.pta.customer.infrastructure.external;

import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.customer.application.ArticleCatalogue;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.ArticleId;

/**
 * Article terms from pta-shopping. The duration comes from the article's duration tag (ONE_YEAR, ONE_MONTH…).
 */
@ApplicationScoped
public class ArticleCatalogueAdapter implements ArticleCatalogue {

    /** Duration of an article without a duration tag. */
    static final Period DEFAULT_DURATION = Period.ofMonths(12);

    @RestClient
    ShoppingClient client;

    @Override
    public Uni<Terms> termsOf(ArticleId article) {
        return client.article(article.id())
                .map(a -> new Terms(durationOf(a.profile()), a.quota() == null ? null : new Quota(a.quota().min(), a.quota().max()),
                        a.name() == null ? null : a.name().content(),
                        tagged(a, "TRIAL"), tagged(a, "SESSION"), giftable(a)))
                .onFailure().transform(f -> failure(article, f));
    }

    @Override
    public Uni<SessionTerms> sessionOf(ArticleId article) {
        return client.article(article.id())
                .map(a -> new SessionTerms(a.name() == null ? null : a.name().content(), namesOf(a),
                        a.course() == null ? null : a.course().cancellationHours()))
                .onFailure().transform(f -> failure(article, f));
    }

    private static Map<String, String> namesOf(ArticleView article) {
        if (article.translations() == null) return Map.of();
        return article.translations().entrySet().stream()
                .filter(t -> t.getValue() != null && t.getValue().name() != null && !t.getValue().name().isBlank())
                .collect(Collectors.toMap(Map.Entry::getKey, t -> t.getValue().name()));
    }

    private static RuntimeException failure(ArticleId article, Throwable f) {
        return f instanceof WebApplicationException wae && wae.getResponse().getStatus() == 404
                ? CustomerProblem.UnknownArticle.toException(article.id()).get()
                : CustomerProblem.ServiceUnavailable.toException("pta-shopping", f.getMessage()).get();
    }

    private static boolean tagged(ArticleView article, String tag) {
        return article.profile() != null && article.profile().stream().anyMatch(t -> tag.equals(t.name()));
    }

    /** A trial is for newcomers, and to be paid by who tries. */
    private static boolean giftable(ArticleView article) {
        var today = LocalDate.now();
        var validity = article.validity();
        return (tagged(article, "SUBSCRIPTION") || tagged(article, "PASS")) && !tagged(article, "TRIAL") && !tagged(article, "PROGRAM")
                && (article.market() == null || article.market().clients())
                && (validity == null || (validity.from() == null || !today.isBefore(validity.from()))
                && (validity.to() == null || !today.isAfter(validity.to())));
    }

    static Period durationOf(List<ArticleView.TagView> profile) {
        if (profile == null) return DEFAULT_DURATION;
        return profile.stream()
                .map(ArticleView.TagView::name)
                .map(ArticleCatalogueAdapter::durationOf)
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(DEFAULT_DURATION);
    }

    private static Period durationOf(String tag) {
        return switch (tag) {
            case "ONE_YEAR" -> Period.ofYears(1);
            case "THREE_MONTHS" -> Period.ofMonths(3);
            case "TWO_MONTHS" -> Period.ofMonths(2);
            case "ONE_MONTH" -> Period.ofMonths(1);
            case "ONE_WEEK" -> Period.ofWeeks(1);
            case "ONE_DAY", "ONE_SESSION" -> Period.ofDays(1);
            default -> null;
        };
    }

    /** The part of pta-shopping's article representation needed here. */
    public record ArticleView(NameView name, List<TagView> profile, QuotaView quota, ValidityView validity, MarketView market,
                              Map<String, TranslationView> translations, CourseView course) {
        public record TranslationView(String name) {
        }

        public record CourseView(Integer cancellationHours) {
        }

        public record ValidityView(LocalDate from, LocalDate to) {
        }

        /** To whom it is offered; absent from an older pta-shopping: to customers. */
        public record MarketView(boolean clients) {
        }

        public record NameView(String content) {
        }

        public record TagView(String name) {
        }

        public record QuotaView(Integer min, Integer max) {
        }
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
}
