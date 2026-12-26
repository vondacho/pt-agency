package ch.obya.pta.booking.infrastructure.data;

import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.domain.vo.Position;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;

/** A venue where sessions take place; its id is the venue's (a UUID, as a string). */
@MongoEntity(collection = "venue")
public class MongoVenueEntity extends ReactivePanacheMongoEntityBase {
    @BsonId
    public String id;
    /** The business the venue belongs to. */
    public String tenantId;
    public String name;
    public String address;
    public String accessNotes;
    public String mapUrl;
    public PositionDocument position;
    public String country;

    Venue toDomain() {
        return new Venue(new VenueId(UUID.fromString(id)), name, address, accessNotes, mapUrl,
                position == null ? null : new Position(position.latitude, position.longitude), country);
    }

    public static class PositionDocument {
        public double latitude;
        public double longitude;

        static PositionDocument of(Position position) {
            if (position == null) return null;
            var d = new PositionDocument();
            d.latitude = position.latitude();
            d.longitude = position.longitude();
            return d;
        }
    }
}
