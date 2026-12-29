package ch.obya.pta.customer.application;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.NewsRepository;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.CustomerId;

/**
 * Tells the clients what happened to the sessions they booked (pta-booking says it): in their language, once, and as long
 * as it is of use.
 */
@ApplicationScoped
public class NewsService {

    private static final Logger LOG = Logger.getLogger(NewsService.class);

    @Inject
    NewsRepository news;
    @Inject
    CustomerRepository customers;
    @Inject
    ArticleCatalogue catalogue;
    @Inject
    BusinessDirectory directory;
    @Inject
    NewsMail mail;
    @Inject
    Tenants tenants;

    /** Keeps it, to be told within a minute. Idempotent. */
    public Uni<Void> hear(News heard) {
        return news.add(heard).replaceWithVoid();
    }

    /** Tells what is to be told to the clients of every business; how many e-mails left. One refused is tried again. */
    public Uni<Integer> tell() {
        var now = now();
        return news.untold().flatMap(untold -> Multi.createFrom().iterable(untold)
                .filter(u -> u.news().toTell(now) || u.news().useless(now))
                .onItem().transformToUniAndConcatenate(u -> tenants.run(TenantId.of(u.business()), () -> tell(u.news(), now))
                        .onFailure().invoke(f -> LOG.errorf(f, "News %s could not be told", u.news().id()))
                        .onFailure().recoverWithItem(false))
                .collect().asList().map(l -> (int) l.stream().filter(told -> told).count()));
    }

    /** Forgets what was told, once JetStream no longer has it either. */
    public Uni<Long> forget() {
        return news.forget(now().minus(News.KEPT));
    }

    private static final class Taken extends RuntimeException {
        Taken() {
            super("told by another", null, false, false);
        }
    }

    private Uni<Boolean> tell(News untold, Instant now) {
        if (untold.useless(now)) {
            LOG.warnf("News %s was not told in time", untold.id());
            return news.change(untold.id(), News::erased).replaceWith(false);
        }
        return news.change(untold.id(), n -> {
                    // another instance does
                    if (!n.toTell(now)) throw new Taken();
                    return n.telling(now);
                })
                .flatMap(n -> customers.findOne(new CustomerId(n.client()))
                        .flatMap(client -> directory.current().flatMap(business -> send(n, client, business))))
                .call(() -> erase(untold.id()))
                .onFailure(Taken.class).recoverWithItem(false);
    }

    private Uni<News> erase(UUID id) {
        return news.change(id, News::erased);
    }

    private Uni<Boolean> send(News n, Customer client, BusinessDirectory.Business business) {
        var address = client == null || client.state().emailAddress() == null ? null : client.state().emailAddress().address();
        if (address == null || business.demo() || business.host() == null) return Uni.createFrom().item(false);
        var spoken = client.state().language();
        var language = spoken != null && business.languages().contains(spoken) ? spoken : business.defaultLanguage();
        return Multi.createFrom().iterable(n.sessions())
                .onItem().transformToUniAndConcatenate(s -> item(n.kind(), s, client, language))
                .collect().asList()
                .flatMap(items -> mail.send(new NewsMail.Letter(n.kind(), language, n.word(), items), address, business))
                .replaceWith(true);
    }

    private Uni<NewsMail.Item> item(News.Kind kind, News.Session s, Customer client, String language) {
        return article(s).map(article -> {
            // a title of the session's own is no article's name: it stays as written
            var title = article.name() != null && article.name().strip().equalsIgnoreCase(s.title().strip())
                    ? article.names().getOrDefault(language, s.title()) : s.title();
            var until = kind == News.Kind.CANCELLED || s.status() != News.Status.BOOKED || article.cancellationHours() == null ? null
                    : s.start().minusHours(article.cancellationHours());
            return new NewsMail.Item(title, s.now(), s.before(), s.status(), given(kind, s, client), until);
        });
    }

    /** What the article adds to the e-mail; it leaves without when pta-shopping does not answer. */
    private Uni<ArticleCatalogue.SessionTerms> article(News.Session s) {
        if (s.article() == null) return Uni.createFrom().item(ArticleCatalogue.SessionTerms.UNKNOWN);
        return catalogue.sessionOf(new ArticleId(s.article())).onFailure().recoverWithItem(f -> {
            LOG.warnf("News told without its article %s: %s", s.article(), f.getMessage());
            return ArticleCatalogue.SessionTerms.UNKNOWN;
        });
    }

    /** What a cancelled session gave back; null when it did not count (an unlimited subscription). */
    private static News.Paid given(News.Kind kind, News.Session s, Customer client) {
        if (kind != News.Kind.CANCELLED) return null;
        if (s.paid() != News.Paid.PASS) return s.paid();
        var unlimited = client.subscriptions().stream().filter(p -> Objects.equals(p.id().id(), s.subscription()))
                .anyMatch(p -> p.state().quota() == null || p.state().quota().max() == null);
        return unlimited ? null : News.Paid.PASS;
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
