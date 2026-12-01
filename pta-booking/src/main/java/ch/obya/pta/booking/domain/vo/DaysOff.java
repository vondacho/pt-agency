package ch.obya.pta.booking.domain.vo;

import java.time.LocalDate;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/** Days the coach takes no appointment, from and to included (holidays, a day off). */
public record DaysOff(LocalDate from, LocalDate to, String note) {
    public DaysOff {
        ifNullThrow(from, CommonProblem.AttributeNotNull.toException("DaysOff.from"));
        to = to == null ? from : to;
        var end = to;
        ifThrow(() -> end.isBefore(from), BookingProblem.AvailabilityInvalid.toException("days off ending after they start"));
    }

    public boolean covers(LocalDate day) {
        return !day.isBefore(from) && !day.isAfter(to);
    }
}
