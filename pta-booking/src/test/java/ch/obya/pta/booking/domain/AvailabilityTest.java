package ch.obya.pta.booking.domain;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.aggregate.Availability.Busy;
import ch.obya.pta.booking.domain.vo.DaysOff;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.OpeningHours;

import static org.assertj.core.api.Assertions.assertThat;

class AvailabilityTest {

    static final LocalDate MONDAY = LocalDate.of(2027, 3, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
    static final LocalDateTime LONG_BEFORE = MONDAY.minusDays(7).atStartOfDay();
    static final Duration HOUR = Duration.ofHours(1);

    private static Availability coach(List<DaysOff> daysOff, Set<String> areas) {
        return new Availability(new InstructorId(UUID.randomUUID()),
                List.of(new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(12, 0), null),
                        new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(18, 0), LocalTime.of(20, 0), Set.of(Format.REMOTE))),
                daysOff, Duration.ofMinutes(30), Duration.ofHours(12), Duration.ofMinutes(30), areas);
    }

    private static List<LocalTime> starts(List<Availability.Slot> slots) {
        return slots.stream().map(s -> s.start().toLocalTime()).toList();
    }

    @Test
    void slots_fill_the_opening_hours_every_step_ending_before_closing() {
        var slots = coach(List.of(), Set.of()).freeSlots(MONDAY, MONDAY, HOUR, Format.HOME, List.of(), LONG_BEFORE);
        assertThat(starts(slots)).containsExactly(LocalTime.of(8, 0), LocalTime.of(8, 30), LocalTime.of(9, 0),
                LocalTime.of(9, 30), LocalTime.of(10, 0), LocalTime.of(10, 30), LocalTime.of(11, 0));
    }

    @Test
    void hours_for_some_formats_only_offer_those() {
        var remote = coach(List.of(), Set.of()).freeSlots(MONDAY, MONDAY, HOUR, Format.REMOTE, List.of(), LONG_BEFORE);
        assertThat(starts(remote)).contains(LocalTime.of(18, 0), LocalTime.of(19, 0)).doesNotContain(LocalTime.of(19, 30));
        var home = coach(List.of(), Set.of()).freeSlots(MONDAY, MONDAY, HOUR, Format.HOME, List.of(), LONG_BEFORE);
        assertThat(starts(home)).doesNotContain(LocalTime.of(18, 0));
    }

    @Test
    void a_busy_slot_keeps_the_buffer_around_it_except_between_two_remote_sessions() {
        var busy = List.of(new Busy(MONDAY.atTime(9, 0), MONDAY.atTime(10, 0), false));
        var home = coach(List.of(), Set.of()).freeSlots(MONDAY, MONDAY, HOUR, Format.HOME, busy, LONG_BEFORE);
        // 08:00 would end at 09:00, with no time to travel: the first free start is 10:30
        assertThat(starts(home)).containsExactly(LocalTime.of(10, 30), LocalTime.of(11, 0));

        var remoteBusy = List.of(new Busy(MONDAY.atTime(18, 0), MONDAY.atTime(19, 0), true));
        var remote = coach(List.of(), Set.of()).freeSlots(MONDAY, MONDAY, HOUR, Format.REMOTE, remoteBusy, LONG_BEFORE);
        // no travel between two remote sessions: 19:00 follows at once (the morning hours offer remote slots too)
        assertThat(starts(remote)).contains(LocalTime.of(19, 0)).doesNotContain(LocalTime.of(18, 0), LocalTime.of(18, 30));
    }

    @Test
    void no_slot_on_days_off_nor_sooner_than_the_notice() {
        var off = coach(List.of(new DaysOff(MONDAY, MONDAY, "Holidays")), Set.of());
        assertThat(off.freeSlots(MONDAY, MONDAY, HOUR, Format.HOME, List.of(), LONG_BEFORE)).isEmpty();

        // 12 hours' notice: from Sunday 22:00, the first start is Monday 10:00
        var late = coach(List.of(), Set.of()).freeSlots(MONDAY, MONDAY, HOUR, Format.HOME, List.of(), MONDAY.minusDays(1).atTime(22, 0));
        assertThat(starts(late)).first().isEqualTo(LocalTime.of(10, 0));
    }

    @Test
    void home_visits_only_in_the_areas() {
        var lisbon = coach(List.of(), Set.of("1000", "1100"));
        assertThat(lisbon.visits("1000-001")).isTrue();
        assertThat(lisbon.visits("1100 054")).isTrue();
        assertThat(lisbon.visits("4000-001")).isFalse();
        assertThat(lisbon.visits(null)).isFalse();
        assertThat(coach(List.of(), Set.of()).visits("4000-001")).isTrue();
    }
}
