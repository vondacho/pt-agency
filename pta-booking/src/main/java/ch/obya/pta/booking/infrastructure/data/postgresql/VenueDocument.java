package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.UUID;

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

    public Venue toDomain() {
        return new Venue(new VenueId(UUID.fromString(id)), name, address, accessNotes, mapUrl);
    }
}
