package ch.obya.pta.storage;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Row;
import io.vertx.mutiny.sqlclient.RowSet;
import io.vertx.mutiny.sqlclient.Tuple;

/**
 * A table of documents in PostgreSQL: each row one aggregate of one business, its state as JSONB.
 * <p>
 * Columns: {@code id text primary key}, {@code tenant_id text not null}, {@code version bigint not null} (raised by
 * each write), {@code data jsonb not null}, {@code updated_at timestamptz not null}. Every statement but those named
 * {@code across…} names the business: another business's document is never read, changed nor removed, even by its id.
 *
 * @param <T> the document's type, mapped to and from JSON with the service's Jackson mapper
 */
public final class Documents<T> {

    /** A document and the version it was read at (for an update only if unchanged since). */
    public record Versioned<T>(String id, long version, T data) {
    }

    private final Pool pool;
    private final String table;
    private final Class<T> type;
    private final ObjectMapper json;

    /**
     * @param schema the service's schema, e.g. {@code shopping}
     * @param table  the table, e.g. {@code article}
     */
    public Documents(Pool pool, ObjectMapper json, String schema, String table, Class<T> type) {
        if (!schema.matches("[a-z_][a-z0-9_]*") || !table.matches("[a-z_][a-z0-9_]*")) {
            throw new IllegalArgumentException("Not a plain name: " + schema + "." + table);
        }
        this.pool = pool;
        this.json = json;
        this.table = schema + "." + table;
        this.type = type;
    }

    public String table() {
        return table;
    }

    /** The business's document; null when it has none of this id. */
    public Uni<T> find(String tenant, String id) {
        return findVersioned(tenant, id).onItem().ifNotNull().transform(Versioned::data);
    }

    public Uni<Versioned<T>> findVersioned(String tenant, String id) {
        return pool.preparedQuery("select id, version, data::text as data from " + table + " where tenant_id = $1 and id = $2")
                .execute(Tuple.of(tenant, id))
                .map(rows -> rows.iterator().hasNext() ? versioned(rows.iterator().next()) : null);
    }

    /** The business's documents matching, in {@code order} (SQL, e.g. {@code data->>'name'}; null: any order). */
    public Uni<List<T>> list(String tenant, Where where, String order) {
        return listVersioned(tenant, where, order).map(l -> l.stream().map(Versioned::data).toList());
    }

    public Uni<List<Versioned<T>>> listVersioned(String tenant, Where where, String order) {
        var parameters = new ArrayList<Object>();
        parameters.add(tenant);
        parameters.addAll(where.parameters());
        return pool.preparedQuery("select id, version, data::text as data from " + table + " where tenant_id = $1 and ("
                        + where.numbered(2) + ")" + orderBy(order))
                .execute(Tuple.from(parameters))
                .map(this::all);
    }

    /** Documents of every business matching (the platform's queries: say so where it is called). */
    public Uni<List<Owned<T>>> acrossBusinesses(Where where, String order) {
        return pool.preparedQuery("select id, tenant_id, version, data::text as data from " + table + " where "
                        + where.numbered(1) + orderBy(order))
                .execute(Tuple.from(where.parameters()))
                .map(rows -> {
                    var out = new ArrayList<Owned<T>>();
                    rows.forEach(r -> out.add(new Owned<>(r.getString("tenant_id"), versioned(r))));
                    return out;
                });
    }

    /** A document and the business whose it is. */
    public record Owned<T>(String tenant, Versioned<T> document) {
    }

    /** How many of the business's documents match. */
    public Uni<Long> count(String tenant, Where where) {
        var parameters = new ArrayList<Object>();
        parameters.add(tenant);
        parameters.addAll(where.parameters());
        return pool.preparedQuery("select count(*) from " + table + " where tenant_id = $1 and (" + where.numbered(2) + ")")
                .execute(Tuple.from(parameters))
                .map(rows -> rows.iterator().next().getLong(0));
    }

    /**
     * Writes the business's document, whatever its version. An id another business holds is refused
     * ({@link IdTakenException}): it is never overwritten.
     */
    public Uni<Void> put(String tenant, String id, T data) {
        return pool.preparedQuery("insert into " + table + " (id, tenant_id, version, data, updated_at) values ($1, $2, 1, $3::text::jsonb, now())"
                        + " on conflict (id) do update set version = " + table + ".version + 1, data = excluded.data, updated_at = now()"
                        + " where " + table + ".tenant_id = excluded.tenant_id")
                .execute(Tuple.of(id, tenant, write(data)))
                .invoke(rows -> {
                    if (rows.rowCount() == 0) throw new IdTakenException(table, id);
                })
                .replaceWithVoid();
    }

    /**
     * Writes the document only if unchanged since read at {@code version} (0: only if new). False when another write
     * came first: read it again and redo the change.
     */
    public Uni<Boolean> putIfVersion(String tenant, String id, T data, long version) {
        if (version == 0) {
            return pool.preparedQuery("insert into " + table + " (id, tenant_id, version, data, updated_at) values ($1, $2, 1, $3::text::jsonb, now())"
                            + " on conflict (id) do nothing")
                    .execute(Tuple.of(id, tenant, write(data)))
                    .map(rows -> rows.rowCount() == 1);
        }
        return pool.preparedQuery("update " + table + " set version = version + 1, data = $4::text::jsonb, updated_at = now()"
                        + " where tenant_id = $1 and id = $2 and version = $3")
                .execute(Tuple.of(tenant, id, version, write(data)))
                .map(rows -> rows.rowCount() == 1);
    }

    /**
     * Changes the business's document: read, changed, written only if unchanged meanwhile, else read and changed again
     * (a few times). Null, and nothing written, when it has none of this id.
     */
    public Uni<T> update(String tenant, String id, java.util.function.UnaryOperator<T> change) {
        return update(tenant, id, change, 5);
    }

    private Uni<T> update(String tenant, String id, java.util.function.UnaryOperator<T> change, int attempts) {
        return findVersioned(tenant, id).flatMap(found -> {
            if (found == null) return Uni.createFrom().nullItem();
            var changed = change.apply(found.data());
            return putIfVersion(tenant, id, changed, found.version()).flatMap(written -> {
                if (written) return Uni.createFrom().item(changed);
                if (attempts <= 1) return Uni.createFrom().failure(new ConcurrentChangeException(table, id));
                return update(tenant, id, change, attempts - 1);
            });
        });
    }

    /** True when the business had it. */
    public Uni<Boolean> delete(String tenant, String id) {
        return pool.preparedQuery("delete from " + table + " where tenant_id = $1 and id = $2")
                .execute(Tuple.of(tenant, id))
                .map(rows -> rows.rowCount() > 0);
    }

    /** Removes the business's documents matching; how many. */
    public Uni<Long> deleteWhere(String tenant, Where where) {
        var parameters = new ArrayList<Object>();
        parameters.add(tenant);
        parameters.addAll(where.parameters());
        return pool.preparedQuery("delete from " + table + " where tenant_id = $1 and (" + where.numbered(2) + ")")
                .execute(Tuple.from(parameters))
                .map(rows -> (long) rows.rowCount());
    }

    /** The businesses having documents matching (e.g. work to do in each). */
    public Uni<List<String>> tenantsWhere(Where where) {
        return pool.preparedQuery("select distinct tenant_id from " + table + " where " + where.numbered(1))
                .execute(Tuple.from(where.parameters()))
                .map(rows -> {
                    var out = new ArrayList<String>();
                    rows.forEach(r -> out.add(r.getString(0)));
                    return out;
                });
    }

    private static String orderBy(String order) {
        return order == null || order.isBlank() ? "" : " order by " + order;
    }

    private List<Versioned<T>> all(RowSet<Row> rows) {
        var out = new ArrayList<Versioned<T>>();
        rows.forEach(r -> out.add(versioned(r)));
        return out;
    }

    private Versioned<T> versioned(Row row) {
        return new Versioned<>(row.getString("id"), row.getLong("version"), read(row.getString("data")));
    }

    private String write(T data) {
        try {
            return json.writeValueAsString(data);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot write a " + type.getSimpleName() + " as JSON", e);
        }
    }

    private T read(String data) {
        try {
            return json.readValue(data, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read a " + type.getSimpleName() + " from " + table, e);
        }
    }

    /** Changed by others again and again while changing it: try later. */
    public static final class ConcurrentChangeException extends RuntimeException {
        public ConcurrentChangeException(String table, String id) {
            super("%s: %s changed concurrently".formatted(table, id));
        }
    }

    /** An id another business holds: never overwritten. */
    public static final class IdTakenException extends RuntimeException {
        public IdTakenException(String table, String id) {
            super("%s: id %s is taken".formatted(table, id));
        }
    }
}
