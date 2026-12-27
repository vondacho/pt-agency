package ch.obya.pta.booking.infrastructure.data;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentReportDocument;

/** Equipment a coach found damaged or missing; its id is a UUID, as a string. */
@MongoEntity(collection = "equipmentReport")
public class MongoEquipmentReportEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business it belongs to. */
    public String tenantId;

    public EquipmentReportDocument data;
}
