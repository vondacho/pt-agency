package ch.obya.pta.tenant.infrastructure.data;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;

import org.bson.Document;
import org.bson.types.Binary;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 */
@ApplicationScoped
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
        return tenants.replaceOne(Filters.eq("_id", tenant.id()), toDocument(tenant), new ReplaceOptions().upsert(true))
                .map(result -> result.getUpsertedId() != null)
                .onFailure(MongoTenantStore::duplicate)
                .transform(f -> new HostTaken("A host of %s already serves another tenant's portal.".formatted(tenant.id())));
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
        var size = dimensions(name, bytes);
        var asset = new Asset(name, Asset.typeOf(name).orElseThrow(), bytes.length,
                size.map(s -> s[0]).orElse(null), size.map(s -> s[1]).orElse(null));
        var document = new Document("_id", tenant + "/" + name)
                .append("tenantId", tenant).append("name", name).append("contentType", asset.contentType())
                .append("size", asset.size()).append("width", asset.width()).append("height", asset.height())
                .append("data", new Binary(bytes)).append("updatedAt", Instant.now());
        return assets.replaceOne(Filters.eq("_id", document.get("_id")), document, new ReplaceOptions().upsert(true))
                .replaceWith(asset);
    }

    @Override
    public Uni<Boolean> removeAsset(String tenant, String name) {
        return assets.deleteOne(Filters.eq("_id", tenant + "/" + name)).map(result -> result.getDeletedCount() > 0);
    }

    private Document toDocument(Tenant tenant) {
        try {
            var document = Document.parse(json.writeValueAsString(tenant));
            document.remove("id");
            var keyed = new Document("_id", tenant.id());
            keyed.putAll(document);
            keyed.put("hostKeys", tenant.hosts().stream().map(h -> key(h.portal(), h.host())).toList());
            return keyed;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Tenant toTenant(Document document) {
        var copy = new Document(document);
        copy.put("id", copy.remove("_id"));
        copy.remove("hostKeys");
        try {
            return json.readValue(copy.toJson(), Tenant.class);
        } catch (JsonProcessingException e) {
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

    /** A picture's width and height, read from its header; absent for other files (and SVG). */
    static Optional<int[]> dimensions(String name, byte[] bytes) {
        if (!name.matches(".*\\.(png|jpg|webp)$")) return Optional.empty();
        try (var input = javax.imageio.ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = javax.imageio.ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return Optional.empty();
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                return Optional.of(new int[]{reader.getWidth(0), reader.getHeight(0)});
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
