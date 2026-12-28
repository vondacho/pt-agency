package ch.obya.pta.shopping.infrastructure.data.postgresql;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.pgclient.PgException;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
import ch.obya.pta.shopping.domain.util.ArticleProblem;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * Articles in PostgreSQL: one row per article, its state a JSONB document (pta-storage). Every statement names the
 * current business: another business's article is never found, changed nor removed, even by its id. The MongoDB
 * adapter replaces it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgArticleRepository implements ArticleRepository {

    private static final String UNIQUE_VIOLATION = "23505";

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<ArticleDocument> articles;

    @PostConstruct
    void init() {
        articles = new Documents<>(pool, json, "shopping", "article", ArticleDocument.class);
    }

    @Override
    public Uni<Article> findOne(ArticleId id) {
        var key = id.id().toString();
        return articles.find(business(), key).onItem().ifNotNull().transform(d -> d.toDomain(key));
    }

    @Override
    public Uni<List<Article>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        var conditions = new ArrayList<Where>();
        criteria.forEach((name, filters) -> filters.forEach(f -> conditions.add(condition(name, f))));
        return list(Where.every(conditions));
    }

    @Override
    public Uni<List<Article>> findAll() {
        return list(Where.all());
    }

    @Override
    public Uni<List<Article>> findAllInTags(Tag... tags) {
        var names = Arrays.stream(tags).map(Tag::name).toArray(String[]::new);
        return list(Where.of("jsonb_exists_any(data->'profile', ?)", (Object) names));
    }

    @Override
    public Uni<List<Offered>> offeredToBusinesses() {
        return articles.acrossBusinesses(Where.of("data->>'businessPrice' is not null and tenant_id <> ?", business()), "data->>'name', id")
                .map(l -> l.stream().map(o -> new Offered(o.tenant(), o.document().data().toDomain(o.document().id()))).toList());
    }

    /** Writes the current business's article; an id another business holds is refused, never overwritten. */
    @Override
    public Uni<ArticleId> save(ArticleId id, Article.State state) {
        return articles.put(business(), id.id().toString(), ArticleDocument.of(state)).replaceWith(id)
                .onFailure(PgArticleRepository::nameTaken).transform(f -> alreadyExisting(state));
    }

    @Override
    public Uni<Article> change(ArticleId id, Consumer<Article> change) {
        var key = id.id().toString();
        var changed = new AtomicReference<Article>();
        return articles.update(business(), key, d -> {
                    var article = d.toDomain(key);
                    change.accept(article);
                    changed.set(article);
                    return ArticleDocument.of(article.state());
                })
                .onItem().ifNotNull().transform(d -> changed.get())
                .onFailure(PgArticleRepository::nameTaken).transform(f -> alreadyExisting(changed.get().state()));
    }

    /** The unique index on the name: another article took it at the same moment. */
    private static boolean nameTaken(Throwable f) {
        return f instanceof PgException e && UNIQUE_VIOLATION.equals(e.getSqlState());
    }

    private static Throwable alreadyExisting(Article.State state) {
        return ArticleProblem.AlreadyExisting.toException(state.name().content(), state.validity().from(), state.validity().to()).get();
    }

    @Override
    public Uni<Void> remove(ArticleId id) {
        return articles.delete(business(), id.id().toString()).replaceWithVoid();
    }

    private Uni<List<Article>> list(Where where) {
        return articles.listVersioned(business(), where, "data->>'name', id")
                .map(rows -> rows.stream().map(r -> r.data().toDomain(r.id())).toList());
    }

    private String business() {
        return tenant.current().value();
    }

    /** An attribute filter as SQL: the attribute's expression is ours, the value is bound. */
    private static Where condition(String attribute, AttributeFilter filter) {
        var expression = switch (attribute) {
            case "id" -> "id";
            case "name" -> "data->>'name'";
            case "price" -> "(data->>'price')::float8";
            case "validFrom" -> "(data->>'validFrom')::date";
            case "validTo" -> "(data->>'validTo')::date";
            default -> throw new IllegalArgumentException("Unknown attribute: " + attribute);
        };
        return Where.compare(expression, comparison(filter.operator()), parameter(filter.value()));
    }

    private static String comparison(AttributeFilter.Operator operator) {
        return switch (operator) {
            case EQUALS -> "=";
            case NOT_EQUALS -> "<>";
            case GREATER_THAN -> ">";
            case GREATER_THAN_EQUALS -> ">=";
            case LESS_THAN -> "<";
            case LESS_THAN_EQUALS -> "<=";
            case LIKE -> "like";
        };
    }

    private static Object parameter(Object value) {
        return switch (value) {
            case ArticleId id -> id.id().toString();
            case UUID id -> id.toString();
            case Name name -> name.content();
            case Text text -> text.content();
            case Price price -> price.value();
            default -> value;
        };
    }
}
