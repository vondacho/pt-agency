package ch.obya.pta.shopping.application;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import jakarta.annotation.Nullable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.common.domain.entity.BaseEntity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.util.EntityFinder;
import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.event.ArticleRemoved;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
import ch.obya.pta.shopping.domain.util.ArticleProblem;
import ch.obya.pta.shopping.domain.repository.FileStore;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.Content;
import ch.obya.pta.shopping.domain.vo.CourseDetails;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;
import ch.obya.pta.shopping.domain.vo.Translation;

import static ch.obya.pta.common.util.search.AttributeFilter.equal;
import static ch.obya.pta.common.util.search.AttributeFilter.notEqual;

@ApplicationScoped
public class ArticleService {

    @Inject
    ArticleRepository repository;

    @Inject
    EventPublisher eventPublisher;

    @Inject
    FileStore files;

    public Uni<ArticleId> create(Name name,
                                 Text description,
                                 Validity validity,
                                 Set<Tag> profile,
                                 Set<Tag> grants,
                                 Quota quota,
                                 Price price,
                                 CourseDetails course,
                                 ch.obya.pta.shopping.domain.vo.AppointmentDetails appointment,
                                 java.util.UUID program,
                                 Boolean soldOut,
                                 java.util.UUID pack,
                                 ch.obya.pta.shopping.domain.vo.Market market,
                                 Map<String, Translation> translations) {
        // before anything is looked up by it
        return Uni.createFrom().item(() -> Article.checkName(name)).flatMap(named -> checkUniqueness(null, named, validity).replaceWith(
                Uni.createFrom().item(() -> {
                            Article.checkPrice(price);
                            Article.checkProgram(profile, program);
                            Article.checkPack(profile, pack);
                            var article = new Article(named, description, validity, profile, grants, quota, price);
                            if (course != null || appointment != null || program != null || soldOut != null || pack != null || market != null || translations != null) {
                                article.modify().describe(course).offer(appointment).sells(program).soldOut(soldOut).sellsPack(pack).market(market).translate(translations).done();
                            }
                            return article;
                        })
                        .flatMap(a -> repository.save(a).replaceWith(a))
                        .flatMap(a -> eventPublisher.publish(a.domainEvents()).replaceWith(a))
                        .map(Article::id)));
    }

    public Uni<Void> modify(ArticleId articleId, Consumer<Article.Modifier> patches) {
        Consumer<Article> change = a -> {
            var modifier = a.modify();
            patches.accept(modifier);
            modifier.done();
        };
        return findOne(articleId)
                .invoke(change)
                .flatMap(a -> checkUniqueness(articleId, a.state().name(), a.state().validity()))
                .flatMap(x -> change(articleId, change))
                .flatMap(a -> eventPublisher.publish(a.domainEvents()));
    }

    /** Changes the article as it is when written: what someone else changed at the same moment is kept. */
    private Uni<Article> change(ArticleId id, Consumer<Article> change) {
        return repository.change(id, change)
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException(Article.class.getSimpleName(), id));
    }

    /**
     * An article name is unique: another article with the same (standardized) name is a conflict, no longer on sale or
     * not. Two created at the same moment: the storage refuses the second.
     */
    private Uni<Void> checkUniqueness(@Nullable ArticleId exclude, Name name, Validity validity) {
        var standardized = name.standardize();
        var criteria = exclude == null
                ? Map.of("name", List.of(equal(standardized)))
                : Map.of("name", List.of(equal(standardized)), "id", List.of(notEqual(exclude)));
        return repository.findByCriteria(criteria)
                .flatMap(found -> found.isEmpty()
                        ? Uni.createFrom().voidItem()
                        : Uni.createFrom().failure(ArticleProblem.AlreadyExisting
                                .toException(standardized.content(), validity.from(), validity.to()).get()));
    }

    public Uni<Void> remove(ArticleId articleId, Boolean force) {
        return findOne(articleId)
                .flatMap(a -> (force ? repository.remove(articleId).call(() -> files.removeAll(articleId)) : change(articleId, Article::close).invoke(closed -> a.close()).replaceWithVoid()).replaceWith(a))
                .flatMap(a -> eventPublisher.publish(force ? Set.of(new ArticleRemoved(articleId)) : a.domainEvents()));
    }

    /** Keeps the file with the digital product, after its other contents. */
    public Uni<Content> addFile(ArticleId article, String title, String fileName, byte[] bytes) {
        return Uni.createFrom().item(() -> Content.file(title, fileName, bytes)).flatMap(content -> findOne(article)
                // refused before the file is written: not a digital product, or full
                .invoke(a -> a.modify().add(content))
                .call(() -> files.put(article, content.id(), bytes))
                .call(() -> modify(article, m -> m.add(content)).onFailure().call(() -> files.remove(article, content.id())))
                .replaceWith(content));
    }

    public Uni<Content> addLink(ArticleId article, String title, String url) {
        return Uni.createFrom().item(() -> Content.link(title, url))
                .call(content -> modify(article, m -> m.add(content)));
    }

    /** A file of the digital product, with its bytes; those of a link, or unknown: 404. */
    public Uni<FileContent> file(ArticleId article, java.util.UUID content) {
        var unknown = CommonProblem.EntityNotFound.toException(Content.class.getSimpleName(), content);
        return findOne(article).map(a -> a.state().contents().stream().filter(c -> c.id().equals(content) && c.isFile()).findFirst().orElseThrow(unknown))
                .flatMap(c -> files.get(article, content).onItem().ifNull().failWith(unknown).map(bytes -> new FileContent(c, bytes)));
    }

    /**
     * What the other businesses offer the current one today: products (sold out ones included) and digital products
     * having something to open.
     */
    public Uni<List<ArticleRepository.Offered>> offers() {
        var today = java.time.LocalDate.now();
        return repository.offeredToBusinesses().map(l -> l.stream()
                .filter(o -> o.article().state().validity().includes(today))
                .filter(o -> !o.article().state().profile().contains(Tag.Default.DIGITAL.toTag()) || !o.article().state().contents().isEmpty())
                .toList());
    }

    public record FileContent(Content content, byte[] bytes) {
    }

    /** Takes a file or link off the digital product: those who bought it no longer have it either. */
    public Uni<Void> removeContent(ArticleId article, java.util.UUID content) {
        return modify(article, m -> m.withdraw(content)).call(() -> files.remove(article, content));
    }

    public Uni<Article> findOne(ArticleId id) {
        return EntityFinder.find(Article.class, id, repository::findOne, CommonProblem.EntityNotFound);
    }

    /**
     * Subscriptions and passes that give access to the given article: their grants cover the article's profile.
     */
    public Uni<List<ArticleId>> eligibleSubscriptionsFor(ArticleId article) {
        return findOne(article)
                .map(a -> a.state().profile() == null ? Set.<Tag>of() : a.state().profile())
                .flatMap(profile -> repository.findAllInTags(Tag.Default.SUBSCRIPTION.toTag(), Tag.Default.PASS.toTag())
                        .map(subscriptions -> subscriptions.stream()
                                .filter(s -> s.state().grants() != null && s.state().grants().containsAll(profile))
                                .map(BaseEntity::id)
                                .toList()));
    }
}
