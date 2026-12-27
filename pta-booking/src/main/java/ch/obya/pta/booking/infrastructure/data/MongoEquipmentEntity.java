package ch.obya.pta.booking.infrastructure.data;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentDocument;

/** A kind of equipment and its counts, replaced only if unchanged since read (version); its id is a UUID, as a string. */
@MongoEntity(collection = "equipment")
public class MongoEquipmentEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business it belongs to. */
    public String tenantId;
    public long version;
    public EquipmentDocument data;
}
