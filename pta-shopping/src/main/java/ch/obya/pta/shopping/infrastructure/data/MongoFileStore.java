package ch.obya.pta.shopping.infrastructure.data;

import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.Binary;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.mongodb.client.model.Filters;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.shopping.domain.repository.FileStore;
import ch.obya.pta.shopping.domain.vo.ArticleId;

/**
 * The files in MongoDB ({@code article_file}), one document each, scoped to the business; one above 16 MB is refused by
 * MongoDB. Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoFileStore implements FileStore {

    @Inject
    TenantContext tenant;

    @Inject
    ReactiveMongoClient client;

    @ConfigProperty(name = "quarkus.mongodb.database")
    String database;

    private ReactiveMongoCollection<Document> files() {
        return client.getDatabase(database).getCollection("article_file");
    }

    private Bson of(ArticleId article) {
        return Filters.and(Filters.eq("tenantId", tenant.current().value()), Filters.eq("article", article.id().toString()));
    }

    private Bson of(ArticleId article, UUID content) {
        return Filters.and(of(article), Filters.eq("_id", content.toString()));
    }

    @Override
    public Uni<Void> put(ArticleId article, UUID content, byte[] bytes) {
        return files().insertOne(new Document("_id", content.toString()).append("tenantId", tenant.current().value())
                .append("article", article.id().toString()).append("data", new Binary(bytes))).replaceWithVoid();
    }

    @Override
    public Uni<byte[]> get(ArticleId article, UUID content) {
        return files().find(of(article, content)).collect().first()
                .onItem().ifNotNull().transform(d -> d.get("data", Binary.class).getData());
    }

    @Override
    public Uni<Void> remove(ArticleId article, UUID content) {
        return files().deleteOne(of(article, content)).replaceWithVoid();
    }

    @Override
    public Uni<Void> removeAll(ArticleId article) {
        return files().deleteMany(of(article)).replaceWithVoid();
    }
}
