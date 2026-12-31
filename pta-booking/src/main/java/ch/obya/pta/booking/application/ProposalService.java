package ch.obya.pta.booking.application;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Availability;
import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.RatingRepository;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.vo.Candidate;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Ratings;
import ch.obya.pta.common.util.search.AttributeFilter;
import lombok.RequiredArgsConstructor;

/**
 * Proposes instructors for the sessions without one: those free then (leading no other session, not on a day off), in
 * the order of the priority policy ({@link Candidate}). A proposal assigns nobody: staff decide. Each session is
 * looked at by itself, so two at the same time may be proposed the same instructor, until one of them is assigned.
 */
@ApplicationScoped
@RequiredArgsConstructor
public class ProposalService {

    private final SessionRepository sessions;
    private final InstructorRepository instructors;
    private final RatingRepository ratings;
    private final AvailabilityRepository availabilities;

    /** The candidates for a session, the best one first; none when nobody is free. */
    public record Proposal(Session session, List<Candidate> candidates) {
    }

    /**
     * For each session between the days (included) which has no instructor, or one who is no longer there; an appointment
     * too, once paid. At a client's home, only those who visit there.
     */
    public Uni<List<Proposal>> between(LocalDate from, LocalDate to) {
        // whole weeks: how many sessions each instructor leads in the week counts
        var period = List.<AttributeFilter>of(AttributeFilter.greaterThanOrEqual(mondayOf(from)),
                AttributeFilter.lessThanOrEqual(mondayOf(to).plusDays(6)));
        return sessions.findByCriteria(Map.of("day", period))
                .flatMap(agenda -> instructors.findAll()
                        .flatMap(team -> ratings.findAll()
                                .flatMap(rated -> availabilities.findAll()
                                        .map(available -> propose(agenda, from, to, team, rated, available)))));
    }

    private static List<Proposal> propose(List<Session> agenda, LocalDate from, LocalDate to, List<Instructor> team,
                                          List<Ratings> rated, List<Availability> available) {
        var now = Instant.now();
        var known = team.stream().map(Instructor::id).collect(Collectors.toSet());
        var led = agenda.stream().filter(s -> s.state().instructor() != null && !s.isExpiredHold(now))
                .collect(Collectors.groupingBy(s -> s.state().instructor()));
        var scores = rated.stream().collect(Collectors.toMap(Ratings::instructor, Ratings::scores));
        var hours = available.stream().collect(Collectors.toMap(Availability::instructor, a -> a));
        return agenda.stream()
                .filter(s -> !s.isBeingPaid() && (s.state().instructor() == null || !known.contains(s.state().instructor())))
                .filter(s -> !day(s).isBefore(from) && !day(s).isAfter(to))
                .map(s -> new Proposal(s, team.stream()
                        .filter(i -> !hours.containsKey(i.id()) || comes(hours.get(i.id()), s))
                        .filter(i -> ledBy(led, i).stream().noneMatch(s::overlaps))
                        .map(i -> new Candidate(i, scores.getOrDefault(i.id(), Map.of()).get(s.articleId()),
                                (int) ledBy(led, i).stream().filter(other -> mondayOf(day(other)).equals(mondayOf(day(s)))).count()))
                        .sorted(Candidate.PRIORITY)
                        .toList()))
                .toList();
    }

    /** Not on a day off, and visiting the client's home if it is there. */
    private static boolean comes(Availability availability, Session session) {
        return availability.daysOff().stream().noneMatch(d -> d.covers(day(session)))
                && (session.homePostcode() == null || availability.visits(session.homePostcode()));
    }

    private static List<Session> ledBy(Map<InstructorId, List<Session>> led, Instructor instructor) {
        return led.getOrDefault(instructor.id(), List.of());
    }

    private static LocalDate day(Session session) {
        return session.state().slot().dow();
    }

    private static LocalDate mondayOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
