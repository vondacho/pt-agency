package ch.obya.pta.booking.infrastructure.messaging;

import java.time.Instant;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;
import io.smallrye.mutiny.Uni;

/** A message the broker did not take: kept to be sent again ({@code outbox} collection). */
@MongoEntity(collection = "outbox")
public class OutboxEntity extends ReactivePanacheMongoEntityBase {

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

    static Uni<Void> keep(BookingEventMessage message) {
        var entity = new OutboxEntity();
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
}
