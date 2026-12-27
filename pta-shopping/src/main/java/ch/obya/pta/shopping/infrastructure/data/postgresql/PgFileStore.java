package ch.obya.pta.shopping.infrastructure.data.postgresql;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.core.buffer.Buffer;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Tuple;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.shopping.domain.repository.FileStore;
import ch.obya.pta.shopping.domain.vo.ArticleId;

/** The files in PostgreSQL (table {@code shopping.article_file}), a row each with its bytes, scoped to the business. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgFileStore implements FileStore {

    @Inject
    Pool pool;

    @Inject
    TenantContext tenant;

    @Override
    public Uni<Void> put(ArticleId article, UUID content, byte[] bytes) {
        return pool.preparedQuery("""
                        insert into shopping.article_file (tenant_id, article, content, data, updated_at)
                        values ($1, $2, $3, $4, now())""")
                .execute(Tuple.of(business(), article.id().toString(), content.toString(), Buffer.buffer(bytes))).replaceWithVoid();
    }

    @Override
    public Uni<byte[]> get(ArticleId article, UUID content) {
        return pool.preparedQuery("select data from shopping.article_file where tenant_id = $1 and article = $2 and content = $3")
                .execute(Tuple.of(business(), article.id().toString(), content.toString()))
                .map(rows -> rows.iterator().hasNext() ? rows.iterator().next().getBuffer("data").getBytes() : null);
    }

    @Override
    public Uni<Void> remove(ArticleId article, UUID content) {
        return pool.preparedQuery("delete from shopping.article_file where tenant_id = $1 and article = $2 and content = $3")
                .execute(Tuple.of(business(), article.id().toString(), content.toString())).replaceWithVoid();
    }

    @Override
    public Uni<Void> removeAll(ArticleId article) {
        return pool.preparedQuery("delete from shopping.article_file where tenant_id = $1 and article = $2")
                .execute(Tuple.of(business(), article.id().toString())).replaceWithVoid();
    }

    private String business() {
        return tenant.current().value();
    }
}
