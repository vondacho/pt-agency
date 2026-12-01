package ch.obya.pta.booking.domain.vo;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Set;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * When the coach takes appointments on a day of the week, e.g. Monday 08:00–12:00.
 *
 * @param formats the formats taken then; empty: all (e.g. evenings for remote sessions only)
 */
public record OpeningHours(DayOfWeek day, LocalTime from, LocalTime to, Set<Format> formats) {
    public OpeningHours {
        ifNullThrow(day, CommonProblem.AttributeNotNull.toException("OpeningHours.day"));
        ifNullThrow(from, CommonProblem.AttributeNotNull.toException("OpeningHours.from"));
        ifNullThrow(to, CommonProblem.AttributeNotNull.toException("OpeningHours.to"));
        ifThrow(() -> !from.isBefore(to), BookingProblem.AvailabilityInvalid.toException("opening hours ending after they start"));
        formats = formats == null ? Set.of() : Set.copyOf(formats);
    }

    public boolean takes(Format format) {
        return formats.isEmpty() || formats.contains(format);
    }
}
