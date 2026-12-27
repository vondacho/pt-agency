package ch.obya.pta.shopping.domain.repository;

import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.shopping.domain.vo.ArticleId;

/** The files of the current business's digital products. */
public interface FileStore {

    Uni<Void> put(ArticleId article, UUID content, byte[] bytes);

    /** {@code null} when unknown. */
    Uni<byte[]> get(ArticleId article, UUID content);

    Uni<Void> remove(ArticleId article, UUID content);

    Uni<Void> removeAll(ArticleId article);
}
