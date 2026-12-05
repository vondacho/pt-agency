package ch.obya.pta.training.infrastructure.data;

import java.time.Instant;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.training.domain.Adoption;

/** A business's adoption of another's exercise; id {@code <business>/<exercise>}. */
@MongoEntity(collection = "adoption")
public class MongoAdoptionEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public String exercise;
    public String owner;
    public String kind;
    public String source;
    public Instant at;

    static MongoAdoptionEntity of(String tenant, Adoption a) {
        var d = new MongoAdoptionEntity();
        d.id = tenant + "/" + a.exercise();
        d.tenantId = tenant;
        d.exercise = a.exercise().toString();
        d.owner = a.owner();
        d.kind = a.kind().name();
        d.source = a.source().toString();
        d.at = a.at();
        return d;
    }

    Adoption toDomain() {
        return new Adoption(UUID.fromString(exercise), owner, Adoption.Kind.valueOf(kind), UUID.fromString(source), at);
    }
}
