package ch.obya.pta.shopping.infrastructure.data;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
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
        var entity = new MongoArticleEntity().set(id, state);
        entity.tenantId = tenant.current().value();
        return MongoArticleEntity.<MongoArticleEntity>mongoCollection()
                .replaceOne(scoped(byId(id)), entity, new ReplaceOptions().upsert(true))
                .replaceWith(id);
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
