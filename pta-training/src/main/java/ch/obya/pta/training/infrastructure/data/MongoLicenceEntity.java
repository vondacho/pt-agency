package ch.obya.pta.training.infrastructure.data;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.training.domain.Licence;

/** A pack held by a business ({@code tenantId}, the buyer); id {@code <buyer>/<pack>}. */
@MongoEntity(collection = "licence")
public class MongoLicenceEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public String pack;
    public String seller;
    public Map<String, String> title;
    public List<String> exercises;
    public String order;
    public Instant at;

    static MongoLicenceEntity of(String buyer, Licence l) {
        var d = new MongoLicenceEntity();
        d.id = buyer + "/" + l.pack();
        d.tenantId = buyer;
        d.pack = l.pack().toString();
        d.seller = l.seller();
        d.title = l.title();
        d.exercises = l.exercises().stream().map(UUID::toString).sorted().toList();
        d.order = l.order().toString();
        d.at = l.at();
        return d;
    }

    Licence toDomain() {
        return new Licence(UUID.fromString(pack), seller, title,
                exercises == null ? null : exercises.stream().map(UUID::fromString).collect(Collectors.toSet()), UUID.fromString(order), at);
    }
}
