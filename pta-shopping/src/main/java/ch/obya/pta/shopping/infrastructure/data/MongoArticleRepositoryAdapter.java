package ch.obya.pta.shopping.infrastructure.data;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.conversions.Bson;

import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
import ch.obya.pta.shopping.domain.util.ArticleProblem;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.Tag;

/**
 * Articles in MongoDB: an article is one document, so each save is atomic. Every query is scoped to the current
 * tenant: another tenant's article is never found, changed nor removed, even by its id. Kept for later: active with the
 * build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoArticleRepositoryAdapter implements ArticleRepository {

    private static final int ATTEMPTS = 5;
    private static final int DUPLICATE_KEY = 11000;
    /** See db/changelog.yaml. */
    private static final String UNIQUE_NAME = "article_unique_name";

    @Inject
    TenantContext tenant;

    @Override
    public Uni<Article> findOne(ArticleId id) {
        return MongoArticleEntity.<MongoArticleEntity>find(scoped(byId(id))).firstResult()
                .onItem().ifNotNull().transform(MongoArticleEntity::toDomain);
    }

    @Override
    public Uni<List<Article>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoArticleEntity.<MongoArticleEntity>find(scoped(MongoArticleEntity.byCriteria(criteria))).list()
                .map(MongoArticleRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Article>> findAll() {
        return MongoArticleEntity.<MongoArticleEntity>find(scoped(Filters.empty())).list()
                .map(MongoArticleRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Article>> findAllInTags(Tag... tags) {
        var names = Arrays.stream(tags).map(Tag::name).collect(Collectors.toSet());
        return MongoArticleEntity.<MongoArticleEntity>find(scoped(MongoArticleEntity.inProfile(names))).list()
                .map(MongoArticleRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Offered>> offeredToBusinesses() {
        return MongoArticleEntity.<MongoArticleEntity>find(Filters.and(Filters.ne("businessPrice", null),
                        Filters.ne("tenantId", tenant.current().value())), com.mongodb.client.model.Sorts.ascending("name")).list()
                .map(l -> l.stream().map(e -> new Offered(e.tenantId, e.toDomain())).toList());
    }

    /** An upsert filtered on the tenant too: an id taken by another tenant fails on the key, it is never replaced. */
    @Override
    public Uni<ArticleId> save(ArticleId id, Article.State state) {
        return MongoArticleEntity.<MongoArticleEntity>find(scoped(byId(id))).firstResult()
                .flatMap(found -> MongoArticleEntity.<MongoArticleEntity>mongoCollection()
                        .replaceOne(scoped(byId(id)), document(id, state, found == null ? 1 : found.version + 1), new ReplaceOptions().upsert(true)))
                .onFailure(MongoArticleRepositoryAdapter::nameTaken).transform(f -> alreadyExisting(state))
                .replaceWith(id);
    }

    @Override
    public Uni<Article> change(ArticleId id, Consumer<Article> change) {
        return change(id, change, ATTEMPTS);
    }

    private Uni<Article> change(ArticleId id, Consumer<Article> change, int attempts) {
        return MongoArticleEntity.<MongoArticleEntity>find(scoped(byId(id))).firstResult()
                .onItem().ifNotNull().transformToUni(found -> {
                    var article = found.toDomain();
                    change.accept(article);
                    // one stored before there were versions has none
                    var unchanged = found.version == 0 ? Filters.in("version", 0L, null) : Filters.eq("version", found.version);
                    return MongoArticleEntity.<MongoArticleEntity>mongoCollection()
                            .replaceOne(Filters.and(scoped(byId(id)), unchanged), document(id, article.state(), found.version + 1))
                            .onFailure(MongoArticleRepositoryAdapter::nameTaken).transform(f -> alreadyExisting(article.state()))
                            .flatMap(r -> r.getMatchedCount() == 1 ? Uni.createFrom().item(article)
                                    : attempts > 1 ? change(id, change, attempts - 1)
                                    : Uni.createFrom().failure(new IllegalStateException("Article %s keeps changing".formatted(id.id()))));
                });
    }

    private MongoArticleEntity document(ArticleId id, Article.State state, long version) {
        var entity = new MongoArticleEntity().set(id, state);
        entity.tenantId = tenant.current().value();
        entity.version = version;
        return entity;
    }

    /** The unique index on the name: another article took it at the same moment. */
    private static boolean nameTaken(Throwable f) {
        return f instanceof MongoWriteException e && e.getCode() == DUPLICATE_KEY && e.getMessage().contains(UNIQUE_NAME);
    }

    private static Throwable alreadyExisting(Article.State state) {
        return ArticleProblem.AlreadyExisting.toException(state.name().content(), state.validity().from(), state.validity().to()).get();
    }

    @Override
    public Uni<Void> remove(ArticleId id) {
        return MongoArticleEntity.delete(scoped(byId(id))).replaceWithVoid();
    }

    private Bson scoped(Bson filter) {
        return Filters.and(Filters.eq("tenantId", tenant.current().value()), filter);
    }

    private static Bson byId(ArticleId id) {
        return Filters.eq("_id", id.id().toString());
    }

    private static List<Article> toDomain(List<MongoArticleEntity> entities) {
        return entities.stream().map(MongoArticleEntity::toDomain).toList();
    }
}
