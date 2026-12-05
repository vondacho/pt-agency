package ch.obya.pta.training.infrastructure.data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.training.domain.Pack;

/** A pack for sale; its price kept as text (exact). */
@MongoEntity(collection = "pack")
public class MongoPackEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public Map<String, String> title;
    public Map<String, String> description;
    public List<String> exercises;
    public String price;
    public String currency;
    public String status;
    public Instant updatedAt;

    static MongoPackEntity of(String tenant, Pack p) {
        var d = new MongoPackEntity();
        d.id = p.id().toString();
        d.tenantId = tenant;
        d.title = p.title();
        d.description = p.description();
        d.exercises = p.exercises().stream().map(UUID::toString).toList();
        d.price = p.price() == null ? null : p.price().toPlainString();
        d.currency = p.currency();
        d.status = p.status().name();
        d.updatedAt = p.updatedAt();
        return d;
    }

    Pack toDomain() {
        return new Pack(UUID.fromString(id), title, description, exercises == null ? List.of() : exercises.stream().map(UUID::fromString).toList(),
                price == null ? null : new BigDecimal(price), currency, Pack.Status.valueOf(status), updatedAt);
    }
}
