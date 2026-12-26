package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.UUID;

import ch.obya.pta.booking.domain.vo.Position;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;

/** A venue where sessions take place; its id is the venue's (a UUID, as a string). */
public class VenueDocument {
    public String id;
    /** The business, for seeds: never stored in the document (the row's). */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String tenantId;
    public String name;
    public String address;
    public String accessNotes;
    public String mapUrl;
    /** where it is on the map; absent: not placed */
    public PositionDocument position;
    public String country;

    public Venue toDomain() {
        return new Venue(new VenueId(UUID.fromString(id)), name, address, accessNotes, mapUrl,
                position == null ? null : new Position(position.latitude, position.longitude), country);
    }

    public static class PositionDocument {
        public double latitude;
        public double longitude;

        public static PositionDocument of(Position position) {
            if (position == null) return null;
            var d = new PositionDocument();
            d.latitude = position.latitude();
            d.longitude = position.longitude();
            return d;
        }
    }
}
