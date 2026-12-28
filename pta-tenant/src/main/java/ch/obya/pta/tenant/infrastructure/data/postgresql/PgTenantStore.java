package ch.obya.pta.tenant.infrastructure.data.postgresql;

import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.Row;
import io.vertx.mutiny.sqlclient.SqlClient;
import io.vertx.mutiny.sqlclient.Tuple;
import io.vertx.pgclient.PgException;

import ch.obya.pta.tenant.application.TenantStore;
import ch.obya.pta.tenant.domain.Asset;
import ch.obya.pta.tenant.domain.Tenant;
import ch.obya.pta.tenant.infrastructure.data.Pictures;

/**
 * The businesses and their files in PostgreSQL (schema tenant): a business is a row, its settings a JSONB document;
 * its portals' hosts a row each, whose key keeps one host from serving two businesses' portals; a file a row with its
 * bytes. The MongoDB store replaces it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgTenantStore implements TenantStore {

    /** PostgreSQL's unique_violation. */
    private static final String UNIQUE = "23505";

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Override
    public Uni<List<Tenant>> findAll() {
        return pool.query("select data::text, version from tenant.tenant order by id").execute()
                .map(rows -> {
                    var out = new ArrayList<Tenant>();
                    rows.forEach(r -> out.add(toTenant(r)));
                    return out;
                });
    }

    @Override
    public Uni<Tenant> findOne(String id) {
        return one("select data::text, version from tenant.tenant where id = $1", Tuple.of(id));
    }

    @Override
    public Uni<Tenant> findByHost(String host, Tenant.Portal portal) {
        return one("select t.data::text, t.version from tenant.tenant t join tenant.tenant_host h on h.tenant_id = t.id where h.host_key = $1",
                Tuple.of(key(portal, Tenant.host(host))));
    }

    /** The business and its hosts in one transaction: a host another business's portal answers at fails on its key. */
    @Override
    public Uni<Boolean> save(Tenant tenant) {
        return pool.withTransaction(tx -> row(tx, tenant).call(() -> hosts(tx, tenant)))
                .onFailure(PgTenantStore::duplicate)
                .transform(f -> new HostTaken("A host of %s already serves another business's portal.".formatted(tenant.id())));
    }

    /** Whether the row is new. With a version, the row is written only at it: none written, the tenant is outdated. */
    private Uni<Boolean> row(SqlClient tx, Tenant tenant) {
        var data = write(tenant.withVersion(null));
        var version = tenant.version();
        if (version != null && version > 0) {
            return tx.preparedQuery("update tenant.tenant set version = version + 1, data = $2::text::jsonb, updated_at = now() where id = $1 and version = $3")
                    .execute(Tuple.of(tenant.id(), data, version))
                    .map(rows -> {
                        if (rows.rowCount() == 0) throw new Outdated(tenant.id());
                        return false;
                    });
        }
        return tx.preparedQuery("""
                        insert into tenant.tenant (id, version, data, updated_at) values ($1, 1, $2::text::jsonb, now())
                        on conflict (id) do %s
                        returning (xmax = 0) as created""".formatted(version != null ? "nothing"
                        : "update set version = tenant.tenant.version + 1, data = excluded.data, updated_at = now()"))
                .execute(Tuple.of(tenant.id(), data))
                .map(rows -> {
                    if (!rows.iterator().hasNext()) throw new Outdated(tenant.id());
                    return rows.iterator().next().getBoolean("created");
                });
    }

    private Uni<Void> hosts(SqlClient tx, Tenant tenant) {
        var keys = tenant.hosts().stream().map(h -> key(h.portal(), h.host()))
                // always in the same order: two tenants asking for the same hosts then wait for each other, never both ways
                .sorted().map(key -> Tuple.of(key, tenant.id())).toList();
        var cleared = tx.preparedQuery("delete from tenant.tenant_host where tenant_id = $1").execute(Tuple.of(tenant.id()));
        if (keys.isEmpty()) return cleared.replaceWithVoid();
        return cleared.flatMap(x -> tx.preparedQuery("insert into tenant.tenant_host (host_key, tenant_id) values ($1, $2)")
                .executeBatch(keys)).replaceWithVoid();
    }

    @Override
    public Uni<List<Asset>> assetsOf(String tenant) {
        return pool.preparedQuery("select name, content_type, size, width, height from tenant.asset where tenant_id = $1 order by name")
                .execute(Tuple.of(tenant))
                .map(rows -> {
                    var out = new ArrayList<Asset>();
                    rows.forEach(r -> out.add(toAsset(r)));
                    return out;
                });
    }

    @Override
    public Uni<Asset.Content> asset(String tenant, String name) {
        return pool.preparedQuery("select name, content_type, size, width, height, content from tenant.asset where tenant_id = $1 and name = $2")
                .execute(Tuple.of(tenant, name))
                .map(rows -> {
                    if (!rows.iterator().hasNext()) return null;
                    var r = rows.iterator().next();
                    return new Asset.Content(toAsset(r), r.getBuffer("content").getBytes());
                });
    }

    @Override
    public Uni<Asset> saveAsset(String tenant, String name, byte[] bytes) {
        var size = Pictures.dimensions(name, bytes);
        var asset = new Asset(name, Asset.typeOf(name).orElseThrow(), bytes.length,
                size.map(s -> s[0]).orElse(null), size.map(s -> s[1]).orElse(null));
        // the tenant's row is kept from being removed until the file is there, for the removal to take it along
        return pool.withTransaction(tx -> tx.preparedQuery("select 1 from tenant.tenant where id = $1 for key share").execute(Tuple.of(tenant))
                .flatMap(rows -> rows.rowCount() == 0 ? Uni.createFrom().nullItem() : tx.preparedQuery("""
                        insert into tenant.asset (tenant_id, name, content_type, size, width, height, content, updated_at)
                        values ($1, $2, $3, $4, $5, $6, $7, now())
                        on conflict (tenant_id, name) do update set content_type = excluded.content_type, size = excluded.size,
                          width = excluded.width, height = excluded.height, content = excluded.content, updated_at = now()""")
                .execute(Tuple.from(List.of(tenant, name, asset.contentType(), asset.size())).addValue(asset.width())
                        .addValue(asset.height()).addValue(io.vertx.core.buffer.Buffer.buffer(bytes)))
                .replaceWith(asset)));
    }

    @Override
    public Uni<Boolean> removeAsset(String tenant, String name) {
        return pool.preparedQuery("delete from tenant.asset where tenant_id = $1 and name = $2")
                .execute(Tuple.of(tenant, name)).map(rows -> rows.rowCount() > 0);
    }

    @Override
    public Uni<Boolean> remove(String tenant) {
        var id = Tuple.of(tenant);
        // its row first (its hosts go with it): it waits for the files being added, removed next, and lets no other in
        return pool.withTransaction(tx -> tx.preparedQuery("delete from tenant.tenant where id = $1").execute(id)
                .call(() -> tx.preparedQuery("delete from tenant.asset where tenant_id = $1").execute(id))
                .map(rows -> rows.rowCount() > 0));
    }

    private Uni<Tenant> one(String sql, Tuple parameters) {
        return pool.preparedQuery(sql).execute(parameters)
                .map(rows -> rows.iterator().hasNext() ? toTenant(rows.iterator().next()) : null);
    }

    private String write(Tenant tenant) {
        try {
            return json.writeValueAsString(tenant);
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    private Tenant toTenant(Row row) {
        var data = row.getString(0);
        try {
            return json.readValue(data, Tenant.class).withVersion(row.getLong("version"));
        } catch (JacksonException e) {
            throw new IllegalStateException("A tenant cannot be read: " + e.getMessage(), e);
        }
    }

    private static Asset toAsset(Row r) {
        return new Asset(r.getString("name"), r.getString("content_type"), r.getLong("size"),
                r.getInteger("width"), r.getInteger("height"));
    }

    private static String key(Tenant.Portal portal, String host) {
        return portal + "|" + host;
    }

    private static boolean duplicate(Throwable f) {
        return f instanceof PgException e && UNIQUE.equals(e.getSqlState());
    }
}
