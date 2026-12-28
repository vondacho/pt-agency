package ch.obya.pta.tenant.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.time.Instant;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;

import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Binary;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;

import io.quarkus.mongodb.FindOptions;
import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.tenant.application.TenantStore;
import ch.obya.pta.tenant.domain.Asset;
import ch.obya.pta.tenant.domain.Tenant;

/**
 * Tenants in MongoDB ({@code tenant}): one document each, shaped as the API's JSON, its id the slug; {@code hostKeys}
 * ({@code PORTAL|host}, uniquely indexed) makes a portal's host belong to one tenant only. Brand files in {@code asset},
 * one document each (id {@code tenant/name}), with their content.
 * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoTenantStore implements TenantStore {

    private final ReactiveMongoCollection<Document> tenants;
    private final ReactiveMongoCollection<Document> assets;
    private final ObjectMapper json;

    MongoTenantStore(ReactiveMongoClient client, @ConfigProperty(name = "quarkus.mongodb.database") String database,
                     ObjectMapper json) {
        this.tenants = client.getDatabase(database).getCollection("tenant");
        this.assets = client.getDatabase(database).getCollection("asset");
        this.json = json;
    }

    @Override
    public Uni<List<Tenant>> findAll() {
        return tenants.find(Filters.empty(), new FindOptions().sort(Sorts.ascending("_id")))
                .collect().asList().map(list -> list.stream().map(this::toTenant).toList());
    }

    @Override
    public Uni<Tenant> findOne(String id) {
        return tenants.find(Filters.eq("_id", id)).collect().first().onItem().ifNotNull().transform(this::toTenant);
    }

    @Override
    public Uni<Tenant> findByHost(String host, Tenant.Portal portal) {
        return tenants.find(Filters.eq("hostKeys", key(portal, Tenant.host(host)))).collect().first()
                .onItem().ifNotNull().transform(this::toTenant);
    }

    @Override
    public Uni<Boolean> save(Tenant tenant) {
        if (tenant.version() == null) {
            return findOne(tenant.id()).flatMap(there -> save(tenant.withVersion(there == null ? 0L : there.version())))
                    .onFailure(Outdated.class).retry().atMost(10);
        }
        var document = toDocument(tenant.withVersion(tenant.version() + 1));
        var saved = tenant.version() == 0
                ? tenants.insertOne(document).replaceWith(true)
                : tenants.replaceOne(at(tenant.id(), tenant.version()), document).map(result -> {
                    if (result.getMatchedCount() == 0) throw new Outdated(tenant.id());
                    return false;
                });
        return saved.onFailure(MongoTenantStore::duplicate)
                .transform(f -> f.getMessage().contains("_id_") ? new Outdated(tenant.id())
                        : new HostTaken("A host of %s already serves another business's portal.".formatted(tenant.id())));
    }

    /** The tenant at this version; one stored before they were counted is at 1. */
    private static Bson at(String id, long version) {
        var counted = Filters.eq("version", version);
        return Filters.and(Filters.eq("_id", id), version == 1 ? Filters.or(counted, Filters.exists("version", false)) : counted);
    }

    @Override
    public Uni<List<Asset>> assetsOf(String tenant) {
        return assets.find(Filters.eq("tenantId", tenant), new FindOptions().projection(Projections.exclude("data")).sort(Sorts.ascending("name")))
                .collect().asList().map(list -> list.stream().map(MongoTenantStore::toAsset).toList());
    }

    @Override
    public Uni<Asset.Content> asset(String tenant, String name) {
        return assets.find(Filters.eq("_id", tenant + "/" + name)).collect().first()
                .onItem().ifNotNull().transform(d -> new Asset.Content(toAsset(d), d.get("data", Binary.class).getData()));
    }

    @Override
    public Uni<Asset> saveAsset(String tenant, String name, byte[] bytes) {
        var size = Pictures.dimensions(name, bytes);
        var asset = new Asset(name, Asset.typeOf(name).orElseThrow(), bytes.length,
                size.map(s -> s[0]).orElse(null), size.map(s -> s[1]).orElse(null));
        var document = new Document("_id", tenant + "/" + name)
                .append("tenantId", tenant).append("name", name).append("contentType", asset.contentType())
                .append("size", asset.size()).append("width", asset.width()).append("height", asset.height())
                .append("data", new Binary(bytes)).append("updatedAt", Instant.now());
        return assets.replaceOne(Filters.eq("_id", document.get("_id")), document, new ReplaceOptions().upsert(true))
                // removed meanwhile: this one goes too
                .flatMap(x -> tenants.find(Filters.eq("_id", tenant)).collect().first())
                .flatMap(there -> there != null ? Uni.createFrom().item(asset) : removeAsset(tenant, name).replaceWith((Asset) null));
    }

    @Override
    public Uni<Boolean> removeAsset(String tenant, String name) {
        return assets.deleteOne(Filters.eq("_id", tenant + "/" + name)).map(result -> result.getDeletedCount() > 0);
    }

    @Override
    public Uni<Boolean> remove(String tenant) {
        // itself first: a file added from now on sees it gone (saveAsset)
        return tenants.deleteOne(Filters.eq("_id", tenant))
                .call(() -> assets.deleteMany(Filters.eq("tenantId", tenant)))
                .map(result -> result.getDeletedCount() > 0);
    }

    private Document toDocument(Tenant tenant) {
        try {
            var document = Document.parse(json.writeValueAsString(tenant));
            document.remove("id");
            var keyed = new Document("_id", tenant.id());
            keyed.putAll(document);
            // left out when there is none: the unique index would take an empty list for a host of its own
            if (!tenant.hosts().isEmpty()) keyed.put("hostKeys", tenant.hosts().stream().map(h -> key(h.portal(), h.host())).toList());
            return keyed;
        } catch (JacksonException e) {
            throw new IllegalStateException(e);
        }
    }

    private Tenant toTenant(Document document) {
        var copy = new Document(document);
        copy.put("id", copy.remove("_id"));
        copy.remove("hostKeys");
        copy.putIfAbsent("version", 1L);
        try {
            return json.readValue(copy.toJson(), Tenant.class);
        } catch (JacksonException e) {
            throw new IllegalStateException("Tenant %s cannot be read: %s".formatted(document.get("_id"), e.getMessage()), e);
        }
    }

    private static Asset toAsset(Document d) {
        return new Asset(d.getString("name"), d.getString("contentType"), d.get("size", Number.class).longValue(),
                d.getInteger("width"), d.getInteger("height"));
    }

    private static String key(Tenant.Portal portal, String host) {
        return portal + "|" + host;
    }

    private static boolean duplicate(Throwable f) {
        return f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY;
    }
}
