package ch.obya.pta.shopping.domain.repository;

import java.util.List;
import java.util.function.Consumer;

import ch.obya.pta.common.domain.repository.EntityRepository;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.Tag;
import io.smallrye.mutiny.Uni;

public interface ArticleRepository extends EntityRepository<Article, ArticleId, Article.State> {

    /**
     * Articles whose profile contains at least one of the given tags.
     */
    Uni<List<Article>> findAllInTags(Tag... tags);

    /**
     * Changes the article: read, changed, written only if nobody changed it meanwhile, else read and changed again.
     * Null, and nothing written, when the business has none of this id. Like a save, it is refused
     * ({@code AlreadyExisting}) when another article has its name.
     */
    Uni<Article> change(ArticleId id, Consumer<Article> change);

    /** An article and the business selling it. */
    record Offered(String seller, Article article) {
    }

    /** The articles the other businesses offer to businesses, by name: the one query across them. */
    Uni<List<Offered>> offeredToBusinesses();
}
