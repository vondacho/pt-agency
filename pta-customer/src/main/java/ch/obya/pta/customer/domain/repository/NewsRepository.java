package ch.obya.pta.customer.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.News;

/** What the current business's clients are to be told of their sessions. */
public interface NewsRepository {

    /** Null when the business has none of this id. */
    Uni<News> findOne(UUID id);

    /** False, and nothing written, when there is one of this id already. */
    Uni<Boolean> add(News news);

    /** Changes the news: when it changed meanwhile, {@code change} applies again to what it became. */
    Uni<News> change(UUID id, UnaryOperator<News> change);

    /** @param business its slug */
    record Untold(String business, News news) {
    }

    /** Those of every business that are still open. */
    Uni<List<Untold>> untold();

    /** Forgets those of every business heard of before, which are no longer open; how many. */
    Uni<Long> forget(Instant before);
}
