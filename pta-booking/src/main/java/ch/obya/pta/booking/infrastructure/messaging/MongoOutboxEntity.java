package ch.obya.pta.booking.infrastructure.messaging;

import java.time.Instant;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;
import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import jakarta.enterprise.context.ApplicationScoped;

/** A message the broker did not take: kept to be sent again ({@code outbox} collection). Kept for later: MongoDB only. */
@MongoEntity(collection = "outbox")
public class MongoOutboxEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String type;
    public Instant occurredAt;
    public String session;
    public String participant;
    public String subscription;
    public String payment;
    public String tenant;
    public Instant keptAt;

    static Uni<Void> keepIt(BookingEventMessage message) {
        var entity = new MongoOutboxEntity();
        entity.id = message.id().toString();
        entity.type = message.type();
        entity.occurredAt = message.occurredAt();
        entity.session = str(message.session());
        entity.participant = str(message.participant());
        entity.subscription = str(message.subscription());
        entity.payment = message.payment();
        entity.tenant = message.tenant();
        entity.keptAt = Instant.now();
        return entity.persistOrUpdate().replaceWithVoid();
    }

    BookingEventMessage toMessage() {
        return new BookingEventMessage(UUID.fromString(id), type, occurredAt, uuid(session), uuid(participant), uuid(subscription), payment, tenant);
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }

    private static UUID uuid(String id) {
        return id == null ? null : UUID.fromString(id);
    }

    /** The outbox in MongoDB. */
    @ApplicationScoped
    @IfBuildProfile("mongodb")
    public static class Store implements Outbox {

        @Override
        public Uni<Void> keep(BookingEventMessage message) {
            return keepIt(message);
        }

        @Override
        public Uni<java.util.List<BookingEventMessage>> kept() {
            return MongoOutboxEntity.<MongoOutboxEntity>listAll(io.quarkus.panache.common.Sort.ascending("keptAt"))
                    .map(l -> l.stream().map(MongoOutboxEntity::toMessage).toList());
        }

        @Override
        public Uni<Void> sent(UUID message) {
            return MongoOutboxEntity.deleteById(message.toString()).replaceWithVoid();
        }
    }
}
