package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

/** News of a client's sessions, as JSON beside what it is looked for by; {@code version} is raised by each write. */
@MongoEntity(collection = "news")
public class MongoNewsEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public long version;
    public boolean open;
    public Instant receivedAt;
    public String json;
}
