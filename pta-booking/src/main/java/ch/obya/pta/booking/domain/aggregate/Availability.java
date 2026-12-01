package ch.obya.pta.booking.domain.aggregate;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.DaysOff;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.OpeningHours;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * When a coach takes appointments, and the free slots that leaves.
 *
 * @param week      the opening hours, per day of the week
 * @param daysOff   holidays and days off
 * @param buffer    kept free between two sessions (travel to a client's home, to the gym); none between two remote ones
 * @param notice    how long before its start an appointment can still be booked
 * @param step      the interval between two possible starts, e.g. every 30 minutes
 * @param homeAreas where home visits are made: postcodes, or their beginnings ("1000" covers 1000-001); empty: anywhere
 */
public record Availability(InstructorId instructor, List<OpeningHours> week, List<DaysOff> daysOff, Duration buffer,
                           Duration notice, Duration step, Set<String> homeAreas) {

    /** A slot already taken in the coach's agenda. */
    public record Busy(LocalDateTime start, LocalDateTime end, boolean remote) {
    }

    /** A free slot for an appointment. */
    public record Slot(LocalDateTime start, LocalDateTime end, InstructorId instructor) {
    }

    public Availability {
        ifNullThrow(instructor, CommonProblem.AttributeNotNull.toException("Availability.instructor"));
        week = week == null ? List.of() : List.copyOf(week);
        daysOff = daysOff == null ? List.of() : List.copyOf(daysOff);
        buffer = buffer == null ? Duration.ZERO : buffer;
        notice = notice == null ? Duration.ZERO : notice;
        step = step == null ? Duration.ofMinutes(30) : step;
        homeAreas = homeAreas == null ? Set.of() : Set.copyOf(homeAreas);
        var b = buffer;
        var n = notice;
        var s = step;
        ifThrow(() -> b.isNegative() || n.isNegative() || s.toMinutes() < 5,
                BookingProblem.AvailabilityInvalid.toException("a buffer and a notice not negative, a step of 5 minutes at least"));
    }

    /** Whether home visits are made at this postcode. */
    public boolean visits(String postcode) {
        if (homeAreas.isEmpty()) return true;
        if (postcode == null || postcode.isBlank()) return false;
        var code = postcode.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        return homeAreas.stream().map(a -> a.replaceAll("\\s", "").toUpperCase(Locale.ROOT)).anyMatch(code::startsWith);
    }

    /**
     * The free slots of {@code duration} for the format between the days {@code from} and {@code to} (included),
     * in chronological order: within the opening hours taking the format, not on days off, not sooner than the
     * notice, and away from the busy slots by the buffer (no buffer between two remote sessions).
     */
    public List<Slot> freeSlots(LocalDate from, LocalDate to, Duration duration, Format format, List<Busy> busy,
                                LocalDateTime now) {
        var earliest = now.plus(notice);
        var slots = new ArrayList<Slot>();
        for (var day = from; !day.isAfter(to); day = day.plusDays(1)) {
            var date = day;
            if (daysOff.stream().anyMatch(d -> d.covers(date))) continue;
            for (var hours : week) {
                if (hours.day() != day.getDayOfWeek() || !hours.takes(format)) continue;
                var close = day.atTime(hours.to());
                for (var start = day.atTime(hours.from()); !start.plus(duration).isAfter(close); start = start.plus(step)) {
                    var end = start.plus(duration);
                    if (start.isBefore(earliest) || conflicts(start, end, format, busy)) continue;
                    slots.add(new Slot(start, end, instructor));
                }
            }
        }
        slots.sort(Comparator.comparing(Slot::start));
        return slots.stream().distinct().toList();
    }

    /** Whether a session at that time would come too close to a busy slot. */
    public boolean conflicts(LocalDateTime start, LocalDateTime end, Format format, List<Busy> busy) {
        return busy.stream().anyMatch(b -> {
            var gap = format == Format.REMOTE && b.remote() ? Duration.ZERO : buffer;
            return start.isBefore(b.end().plus(gap)) && b.start().isBefore(end.plus(gap));
        });
    }
}
