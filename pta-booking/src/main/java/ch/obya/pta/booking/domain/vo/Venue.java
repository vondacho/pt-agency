package ch.obya.pta.booking.domain.vo;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifEmptyThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * A place where sessions take place.
 *
 * @param accessNotes how to get there and in, e.g. the room or the meeting point
 * @param mapUrl      a link to a map of the place, instead of one made from its position
 * @param position    where it is on the map, if known
 * @param country     the country it is in (ISO 3166-1, two letters: CH), if known
 */
public record Venue(VenueId id, String name, String address, String accessNotes, String mapUrl, Position position,
                    String country) {
    public Venue {
        ifNullThrow(id, CommonProblem.AttributeNotNull.toException("Venue.id"));
        ifNullThrow(name, CommonProblem.AttributeNotNull.toException("Venue.name"));
        ifEmptyThrow(name, CommonProblem.AttributeNotEmpty.toException("Venue.name"));
        ifThrow(() -> country != null && !country.matches("[A-Z]{2}"), BookingProblem.CountryInvalid.toException(country));
    }
}
