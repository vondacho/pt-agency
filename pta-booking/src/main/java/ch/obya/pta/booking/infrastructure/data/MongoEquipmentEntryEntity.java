package ch.obya.pta.booking.infrastructure.data;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentEntryDocument;

/** A line of a kind of equipment's history; its id is a UUID, as a string. */
@MongoEntity(collection = "equipmentEntry")
public class MongoEquipmentEntryEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business it belongs to. */
    public String tenantId;

    public EquipmentEntryDocument data;
}
