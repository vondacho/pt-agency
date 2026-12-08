package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Tuple;

import ch.obya.pta.training.application.PictureStore;
import ch.obya.pta.training.domain.Picture;

/** The pictures in PostgreSQL (table {@code training.picture}), a row each with its bytes, scoped to the business. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgPictureStore implements PictureStore {

    @Inject
    TrainingTables tables;

    @Override
    public Uni<Void> put(UUID exercise, Picture picture, byte[] bytes) {
        return tables.pool().preparedQuery("""
                        insert into training.picture (tenant_id, exercise, name, content_type, size, content, updated_at)
                        values ($1, $2, $3, $4, $5, $6, now())
                        on conflict (tenant_id, exercise, name) do update set content_type = excluded.content_type,
                          size = excluded.size, content = excluded.content, updated_at = now()""")
                .execute(Tuple.of(tables.business(), exercise.toString(), picture.name(), picture.contentType(), picture.size(),
                        io.vertx.core.buffer.Buffer.buffer(bytes)))
                .replaceWithVoid();
    }

    @Override
    public Uni<Content> get(UUID exercise, String name) {
        return getOf(tables.business(), exercise, name);
    }

    /** A picture of an exercise of the business {@code owner}. */
    Uni<Content> getOf(String owner, UUID exercise, String name) {
        return tables.pool().preparedQuery("select name, content_type, size, content from training.picture where tenant_id = $1 and exercise = $2 and name = $3")
                .execute(Tuple.of(owner, exercise.toString(), name))
                .map(rows -> {
                    if (!rows.iterator().hasNext()) return null;
                    var r = rows.iterator().next();
                    return new Content(new Picture(r.getString("name"), r.getString("content_type"), r.getLong("size")),
                            r.getBuffer("content").getBytes());
                });
    }

    @Override
    public Uni<Void> remove(UUID exercise, String name) {
        return tables.pool().preparedQuery("delete from training.picture where tenant_id = $1 and exercise = $2 and name = $3")
                .execute(Tuple.of(tables.business(), exercise.toString(), name)).replaceWithVoid();
    }

    @Override
    public Uni<Void> removeAll(UUID exercise) {
        return tables.pool().preparedQuery("delete from training.picture where tenant_id = $1 and exercise = $2")
                .execute(Tuple.of(tables.business(), exercise.toString())).replaceWithVoid();
    }
}
