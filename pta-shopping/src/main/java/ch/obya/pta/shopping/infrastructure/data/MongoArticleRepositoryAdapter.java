package ch.obya.pta.shopping.infrastructure.data;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import com.mongodb.client.model.Filters;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.Tag;

/** Articles in MongoDB: an article is one document, so each save is atomic. */
@ApplicationScoped
public class MongoArticleRepositoryAdapter implements ArticleRepository {

    @Override
    public Uni<Article> findOne(ArticleId id) {
        return MongoArticleEntity.<MongoArticleEntity>findById(id.id().toString())
                .onItem().ifNotNull().transform(MongoArticleEntity::toDomain);
    }

    @Override
    public Uni<List<Article>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoArticleEntity.<MongoArticleEntity>find(MongoArticleEntity.byCriteria(criteria)).list()
                .map(MongoArticleRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Article>> findAll() {
        return MongoArticleEntity.<MongoArticleEntity>listAll().map(MongoArticleRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Article>> findAllInTags(Tag... tags) {
        var names = Arrays.stream(tags).map(Tag::name).collect(Collectors.toSet());
        return MongoArticleEntity.<MongoArticleEntity>find(MongoArticleEntity.inProfile(names)).list()
                .map(MongoArticleRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<ArticleId> save(ArticleId id, Article.State state) {
        return new MongoArticleEntity().set(id, state).persistOrUpdate().replaceWith(id);
    }

    @Override
    public Uni<Void> remove(ArticleId id) {
        return MongoArticleEntity.delete(Filters.eq("_id", id.id().toString())).replaceWithVoid();
    }

    private static List<Article> toDomain(List<MongoArticleEntity> entities) {
        return entities.stream().map(MongoArticleEntity::toDomain).toList();
    }
}
