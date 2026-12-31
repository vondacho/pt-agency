package ch.obya.pta.booking.application;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.event.ClientNews;
import ch.obya.pta.booking.domain.event.ClientNews.Item;
import ch.obya.pta.booking.domain.event.ClientNews.Kind;
import ch.obya.pta.booking.domain.event.ClientNews.Moment;
import ch.obya.pta.booking.domain.event.ClientNews.Paid;
import ch.obya.pta.booking.domain.event.ClientNews.Status;
import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;
import lombok.RequiredArgsConstructor;

/**
 * Who is to be told what of a change, by comparing the sessions before and after it: cancelled, moved (another time or
 * place), a seat from the waiting list, confirmed, an appointment that someone else leads. Not told: who made the change themselves, who came already, and anyone
 * of a session which has started.
 */
@ApplicationScoped
@RequiredArgsConstructor
public class ClientsTold {

    /** The longest word of the business, in characters. */
    static final int LONGEST_WORD = 300;

    /** What a mail program would turn into a link: as in the messages of pta-customer's gifts. */
    private static final Pattern LINK = Pattern.compile(
            "://|\\bwww\\.|\\b[a-z0-9-]{2,}\\.(com|net|org|info|biz|ch|li|fr|de|at|it|es|pt|eu|uk|io|app|shop|site|online|xyz|top|link|ru|cn)\\b",
            Pattern.CASE_INSENSITIVE);

    private final VenueRepository venues;
    private final InstructorRepository instructors;

    /** A session as it was. */
    private record Was(Session.Plan plan, Map<ParticipantId, Booking> bookings) {
    }

    /** The sessions as they were before a change: to take before it. */
    public static final class Before {
        private final Map<SessionId, Was> sessions = new LinkedHashMap<>();

        private Before(Collection<Session> all) {
            all.forEach(s -> sessions.put(s.id(), new Was(s.plan(), bookingsOf(s))));
        }
    }

    public static Before before(Collection<Session> sessions) {
        return new Before(sessions);
    }

    /** The business's word as it is sent: null when there is none; refused when too long, or with a link. */
    public static String checked(String word) {
        if (word == null || word.isBlank()) return null;
        var words = word.strip();
        if (words.codePointCount(0, words.length()) > LONGEST_WORD) {
            throw (RuntimeException) BookingProblem.WordInvalid.toException("at most %d characters".formatted(LONGEST_WORD)).get();
        }
        if (LINK.matcher(words).find()) throw (RuntimeException) BookingProblem.WordInvalid.toException("no links").get();
        return words;
    }

    /** What to tell of sessions cancelled: {@code after} holds the bookings left, of those who came. */
    public Uni<List<ClientNews>> cancelled(Before before, List<Session> after, String word) {
        return tell(before, after, null, word, ClientsTold::lost);
    }

    /** What to tell of sessions changed, but to {@code actor}, who did it (null: the business did). */
    public Uni<List<ClientNews>> changed(Before before, List<Session> after, ParticipantId actor, String word) {
        return tell(before, after, actor, word, ClientsTold::happened);
    }

    private record Fact(Kind kind, ParticipantId participant, Session session, Was was, Booking booking) {
    }

    private interface Comparison {
        Stream<Fact> of(Session session, Was was);
    }

    private Uni<List<ClientNews>> tell(Before before, List<Session> after, ParticipantId actor, String word, Comparison comparison) {
        var now = LocalDateTime.now();
        var facts = after.stream()
                .filter(s -> LocalDateTime.of(before.sessions.get(s.id()).plan().slot().dow(), before.sessions.get(s.id()).plan().slot().start()).isAfter(now)
                        && s.startsAt().isAfter(now))
                .flatMap(s -> comparison.of(s, before.sessions.get(s.id())))
                .filter(f -> !f.participant().equals(actor))
                .toList();
        if (facts.isEmpty()) return Uni.createFrom().item(List.of());
        var places = facts.stream().flatMap(f -> Stream.of(f.was().plan().venue(), f.session().state().venue())).filter(Objects::nonNull).distinct().toList();
        return Multi.createFrom().iterable(places)
                .onItem().transformToUniAndConcatenate(venues::findOne)
                .collect().asList()
                .flatMap(known -> coachesOf(facts).map(coach -> {
                    var venue = known.stream().collect(Collectors.toMap(Venue::id, v -> v));
                    // one per client and kind, the sessions in chronological order
                    var perClient = new LinkedHashMap<List<Object>, List<Fact>>();
                    facts.stream().sorted(java.util.Comparator.comparing(f -> f.session().startsAt()))
                            .forEach(f -> perClient.computeIfAbsent(List.of(f.participant(), f.kind()), k -> new ArrayList<>()).add(f));
                    var at = Instant.now();
                    return perClient.values().stream()
                            .map(all -> new ClientNews(all.getFirst().kind(), all.getFirst().participant(),
                                    // about what the business did, not what came of it for others
                                    OF_THE_BUSINESS.contains(all.getFirst().kind()) ? word : null,
                                    all.stream().map(f -> item(f, venue, coach)).toList(), at))
                            .toList();
                }));
    }

    /** What the business did itself: its word is about it. */
    private static final Set<Kind> OF_THE_BUSINESS = Set.of(Kind.CANCELLED, Kind.MOVED, Kind.COACH);

    /** The names of those who now lead what someone else did. */
    private Uni<Map<InstructorId, String>> coachesOf(List<Fact> facts) {
        return Multi.createFrom().iterable(facts.stream().filter(ClientsTold::led).map(f -> f.session().state().instructor()).distinct().toList())
                .onItem().transformToUniAndConcatenate(instructors::findOne)
                .collect().asList()
                .map(known -> known.stream().collect(Collectors.toMap(Instructor::id, Instructor::name)));
    }

    /** Whether it is of an appointment that someone else leads now. */
    private static boolean led(Fact f) {
        return (f.kind() == Kind.MOVED || f.kind() == Kind.COACH) && anotherLeads(f.session(), f.was().plan());
    }

    /** One expects a person at an appointment, not in a class; nobody yet is no news either. */
    private static boolean anotherLeads(Session session, Session.Plan was) {
        var instructor = session.state().instructor();
        return session.isAppointment() && instructor != null && !instructor.equals(was.instructor());
    }

    private static Stream<Fact> lost(Session session, Was was) {
        return was.bookings().entrySet().stream()
                .filter(e -> session.findBooking(e.getKey()).isEmpty())
                .map(e -> new Fact(Kind.CANCELLED, e.getKey(), session, was, e.getValue()));
    }

    private static Stream<Fact> happened(Session session, Was was) {
        var moved = moved(was.plan(), session.plan());
        return bookingsOf(session).entrySet().stream().flatMap(e -> {
            var old = was.bookings().get(e.getKey());
            if (old == null) return Stream.empty();
            var booking = e.getValue();
            var kinds = new ArrayList<Kind>();
            if (old.status() == Booking.Status.WAITING && booking.status() != Booking.Status.WAITING) {
                // they learn when and where with it
                kinds.add(Kind.SEATED);
            } else {
                // one e-mail when both change
                if (moved) kinds.add(Kind.MOVED);
                else if (anotherLeads(session, was.plan())) kinds.add(Kind.COACH);
                if (old.status() == Booking.Status.PREBOOKED && booking.status() == Booking.Status.DONE) kinds.add(Kind.CONFIRMED);
            }
            return kinds.stream().map(kind -> new Fact(kind, e.getKey(), session, was, booking));
        });
    }

    /** Whether one has to come at another time, or elsewhere. */
    private static boolean moved(Session.Plan was, Session.Plan is) {
        return !was.slot().dow().equals(is.slot().dow()) || !was.slot().start().equals(is.slot().start()) || !was.slot().stop().equals(is.slot().stop())
                || !Objects.equals(was.venue(), is.venue()) || !Objects.equals(was.location(), is.location());
    }

    private static Item item(Fact f, Map<VenueId, Venue> venues, Map<InstructorId, String> coaches) {
        var cancelled = f.kind() == Kind.CANCELLED;
        var booking = f.booking();
        var charged = booking.status() == Booking.Status.DONE;
        var paid = !cancelled ? null : booking.payment() != null ? Paid.ONLINE : charged && booking.subscription() != null ? Paid.PASS : Paid.NOTHING;
        return new Item(f.session().id(), f.session().articleId(), f.session().state().title(), moment(f.session().plan(), venues),
                f.kind() == Kind.MOVED ? moment(f.was().plan(), venues) : null,
                switch (booking.status()) {
                    case DONE -> Status.BOOKED;
                    case PREBOOKED -> Status.PREBOOKED;
                    case WAITING -> Status.WAITING;
                },
                paid, paid == Paid.PASS ? booking.subscription() : null, led(f) ? coaches.get(f.session().state().instructor()) : null);
    }

    /** At a venue, the location is its name, or the room in it. */
    private static Moment moment(Session.Plan plan, Map<VenueId, Venue> venues) {
        var venue = plan.venue() == null ? null : venues.get(plan.venue());
        var location = plan.location().name();
        var place = venue == null || venue.name().equals(location) ? location : venue.name() + ", " + location;
        return new Moment(LocalDateTime.of(plan.slot().dow(), plan.slot().start()), LocalDateTime.of(plan.slot().dow(), plan.slot().stop()),
                place, venue == null ? null : venue.address());
    }

    private static Map<ParticipantId, Booking> bookingsOf(Session session) {
        return session.bookings().stream().collect(Collectors.toMap(b -> b.id().participant(), b -> b));
    }
}
