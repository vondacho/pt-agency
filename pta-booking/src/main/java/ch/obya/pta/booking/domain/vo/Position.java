package ch.obya.pta.booking.domain.vo;

import ch.obya.pta.booking.domain.util.BookingProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/** A point on the map, in degrees (WGS 84): latitude from -90 to 90, longitude from -180 to 180. */
public record Position(double latitude, double longitude) {
    public Position {
        // not a number is in no range
        ifThrow(() -> !(Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180),
                BookingProblem.PositionInvalid.toException(latitude, longitude));
    }
}
