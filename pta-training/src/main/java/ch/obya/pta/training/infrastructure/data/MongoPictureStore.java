package ch.obya.pta.training.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.Document;
import org.bson.types.Binary;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.PictureStore;
import ch.obya.pta.training.domain.Picture;

/** The pictures in MongoDB ({@code picture}), one document each: {@code <exercise>/<name>}, scoped to the business. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoPictureStore implements PictureStore {

    @Inject
    MongoTenantScope tenant;

    @Inject
    ReactiveMongoClient client;

    @ConfigProperty(name = "quarkus.mongodb.database")
    String database;

    private ReactiveMongoCollection<Document> pictures() {
        return client.getDatabase(database).getCollection("picture");
    }

    private static String key(UUID exercise, String name) {
        return exercise + "/" + name;
    }

    @Override
    public Uni<Void> put(UUID exercise, Picture picture, byte[] bytes) {
        var document = new Document("_id", key(exercise, picture.name())).append(MongoTenantScope.FIELD, tenant.id())
                .append("exercise", exercise.toString()).append("name", picture.name())
                .append("contentType", picture.contentType()).append("size", picture.size()).append("data", new Binary(bytes));
        return pictures().replaceOne(tenant.byId(key(exercise, picture.name())), document, new ReplaceOptions().upsert(true)).replaceWithVoid();
    }

    @Override
    public Uni<Content> get(UUID exercise, String name) {
        return getOf(tenant.id(), exercise, name);
    }

    /** A picture of an exercise of the business {@code owner}. */
    Uni<Content> getOf(String owner, UUID exercise, String name) {
        return pictures().find(Filters.and(Filters.eq(MongoTenantScope.FIELD, owner), Filters.eq("_id", key(exercise, name)))).collect().first()
                .onItem().ifNotNull().transform(d -> new Content(new Picture(d.getString("name"), d.getString("contentType"),
                        ((Number) d.get("size")).longValue()), d.get("data", Binary.class).getData()));
    }

    @Override
    public Uni<Void> remove(UUID exercise, String name) {
        return pictures().deleteOne(tenant.byId(key(exercise, name))).replaceWithVoid();
    }

    @Override
    public Uni<Void> removeAll(UUID exercise) {
        return pictures().deleteMany(tenant.filter(Filters.eq("exercise", exercise.toString()))).replaceWithVoid();
    }
}
