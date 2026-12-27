package ch.obya.pta.booking.infrastructure.data;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentNeedsDocument;

/** What a class needs of the equipment; its id is the article's. */
@MongoEntity(collection = "equipmentNeed")
public class MongoEquipmentNeedEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business it belongs to. */
    public String tenantId;

    public EquipmentNeedsDocument data;
}
