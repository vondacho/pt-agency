package ch.obya.pta.training.infrastructure.data;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.training.domain.Purchase;

/** A pack a customer bought; id {@code <business>/<customer>/<pack>}. */
@MongoEntity(collection = "purchase")
public class MongoPurchaseEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public String customer;
    public String pack;
    public Map<String, String> title;
    public Map<String, String> description;
    public List<String> exercises;
    public String order;
    public Instant at;

    static MongoPurchaseEntity of(String business, Purchase p) {
        var d = new MongoPurchaseEntity();
        d.id = business + "/" + p.customer() + "/" + p.pack();
        d.tenantId = business;
        d.customer = p.customer().toString();
        d.pack = p.pack().toString();
        d.title = p.title();
        d.description = p.description();
        d.exercises = p.exercises().stream().map(UUID::toString).toList();
        d.order = p.order().toString();
        d.at = p.at();
        return d;
    }

    Purchase toDomain() {
        return new Purchase(UUID.fromString(customer), UUID.fromString(pack), title, description,
                exercises == null ? null : exercises.stream().map(UUID::fromString).toList(), UUID.fromString(order), at);
    }
}
