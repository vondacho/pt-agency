package ch.obya.pta.booking.infrastructure.data;

import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;

/** An instructor leading sessions; its id is the instructor's (a UUID, as a string). */
@MongoEntity(collection = "instructor")
public class MongoInstructorEntity extends ReactivePanacheMongoEntityBase {
    @BsonId
    public String id;
    /** The business the instructor belongs to. */
    public String tenantId;
    public String name;
    public String bio;

    Instructor toDomain() {
        return new Instructor(new InstructorId(UUID.fromString(id)), name, bio);
    }
}
