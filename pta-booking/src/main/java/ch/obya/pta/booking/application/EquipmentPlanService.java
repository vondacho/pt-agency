package ch.obya.pta.booking.application;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.repository.EquipmentNeedRepository;
import ch.obya.pta.booking.domain.repository.EquipmentRepository;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.domain.vo.EquipmentNeeds;
import ch.obya.pta.booking.domain.vo.EquipmentNeeds.Need;
import ch.obya.pta.booking.domain.vo.EquipmentUse;
import ch.obya.pta.booking.domain.vo.Format;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.common.domain.util.CommonProblem;

/** What the classes need of the equipment: what their sessions will lack, and what they used. */
@ApplicationScoped
public class EquipmentPlanService {

    @Inject
    EquipmentNeedRepository needs;

    @Inject
    EquipmentRepository equipment;

    @Inject
    SessionRepository sessions;

    @Inject
    VenueRepository venues;

    /** So many pieces short for a session, at its worst moment. */
    public record Shortage(Session session, Equipment equipment, int missing) {
    }

    /** So many of a kind for a session. */
    public record Needed(Equipment equipment, int quantity) {
    }

    /** @param pieces those used in each session, added up */
    public record Uses(UUID id, String name, int sessions, int pieces) {
    }

    /**
     * @param sessions how many sessions used it
     * @param byHand   the uses noted by the staff, out of the sessions
     * @param venues   by venue (id null: none of the business's), the most used first
     * @param classes  by class (article), the most used first
     */
    public record Usage(LocalDate from, LocalDate to, int sessions, int pieces, int byHand, List<Uses> venues, List<Uses> classes) {
    }

    public Uni<List<EquipmentNeeds>> needs() {
        return needs.findAll();
    }

    /** Replaces what a class needs, of equipment in use. */
    public Uni<EquipmentNeeds> need(EquipmentNeeds given) {
        return equipment.findAll().flatMap(all -> {
            var known = byId(all);
            given.needs().forEach(n -> {
                if (!known.containsKey(n.equipment())) throw CommonProblem.EntityNotFound.toException("Equipment", n.equipment()).get();
            });
            return needs.findAll().map(before -> given.after(of(before, given.article()))).call(needs::save);
        });
    }

    /** What a session needs for those who booked it. */
    public Uni<List<Needed>> forSession(SessionId id) {
        return sessions.findOne(id).onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Session", id.id()))
                .flatMap(session -> needs.findAll().flatMap(all -> equipment.findAll().map(kinds -> {
                    var known = byId(kinds);
                    return of(all, session.articleId()).needs().stream().filter(n -> known.containsKey(n.equipment()))
                            .map(n -> new Needed(known.get(n.equipment()), n.forPeople(booked(session)))).filter(n -> n.quantity() > 0).toList();
                })));
    }

    /** What the sessions between the days will lack if they are full; nothing for those held already. */
    public Uni<List<Shortage>> shortages(LocalDate from, LocalDate to) {
        var today = LocalDate.now();
        var start = from.isBefore(today) ? today : from;
        if (to.isBefore(start)) return Uni.createFrom().item(List.of());
        return needs.findAll().flatMap(all -> all.isEmpty() ? Uni.createFrom().item(List.of())
                : equipment.findAll().flatMap(kinds -> between(start, to).map(found -> shortages(found, all, kinds))));
    }

    /**
     * At each moment, what the sessions of a venue need over what is usable there is taken from what has no fixed place;
     * the venues share it. Told to each session of a venue that lacks some: its venue's part, no more than what is missing in all.
     */
    static List<Shortage> shortages(List<Session> sessions, List<EquipmentNeeds> needs, List<Equipment> kinds) {
        var now = Instant.now();
        var out = new ArrayList<Shortage>();
        var byDay = sessions.stream().filter(s -> !s.isExpiredHold(now)).collect(Collectors.groupingBy(s -> s.state().slot().dow()));
        for (var kind : kinds) {
            if (kind.archived()) continue;
            byDay.values().forEach(day -> {
                record Wants(Session session, UUID place, int quantity) {
                }
                var wants = day.stream().map(s -> new Wants(s, place(s), of(needs, s.articleId()).needs().stream()
                        .filter(n -> n.equipment().equals(kind.id())).mapToInt(n -> n.forPeople(ifFull(s))).sum())).filter(w -> w.quantity() > 0).toList();
                // the need only grows when a session starts
                var worst = new HashMap<Session, Integer>();
                for (var at : wants.stream().map(w -> w.session().state().slot().start()).distinct().toList()) {
                    var there = wants.stream().filter(w -> runsAt(w.session(), at)).toList();
                    var lacking = new HashMap<UUID, Integer>();
                    there.forEach(w -> lacking.merge(w.place(), w.quantity(), Integer::sum));
                    // null: no venue, only what has no fixed place serves it
                    lacking.replaceAll((place, n) -> Math.max(0, n - (place == null ? 0 : usable(kind, place))));
                    var missing = lacking.values().stream().mapToInt(Integer::intValue).sum() - usable(kind, null);
                    if (missing <= 0) continue;
                    there.stream().filter(w -> lacking.get(w.place()) > 0)
                            .forEach(w -> worst.merge(w.session(), Math.min(missing, lacking.get(w.place())), Math::max));
                }
                worst.forEach((session, missing) -> out.add(new Shortage(session, kind, missing)));
            });
        }
        out.sort(Comparator.comparing((Shortage s) -> s.session().startsAt()).thenComparing(s -> s.session().id().id()).thenComparing(s -> s.equipment().name()));
        return out;
    }

    /**
     * Writes down what the sessions held between the days used, each once: for the participants who came, or were not
     * said to be missing. Nothing for a session short of participants, nor for one held before the need was told.
     */
    public Uni<Void> writeUsage(LocalDate from, LocalDate to) {
        return needs.findAll().flatMap(all -> all.isEmpty() ? Uni.createFrom().voidItem()
                : equipment.findAll().flatMap(kinds -> venues.findAllVenues().flatMap(places -> between(from, to).flatMap(held -> {
                    var used = byId(kinds);
                    used.values().removeIf(Equipment::archived);
                    var names = places.stream().collect(Collectors.toMap(v -> v.id().id(), Venue::name));
                    var lines = held.stream().filter(EquipmentPlanService::tookPlace).flatMap(s -> of(all, s.articleId()).needs().stream()
                            .filter(n -> used.containsKey(n.equipment()) && !s.startsAt().isBefore(n.since()) && n.forPeople(came(s)) > 0)
                            .map(n -> line(s, n, names))).toList();
                    return Multi.createFrom().iterable(lines).onItem().transformToUniAndConcatenate(equipment::use).collect().asList().replaceWithVoid();
                }))));
    }

    /** Its id comes from the session and the equipment: written once. */
    private static EquipmentEntry line(Session s, Need n, Map<UUID, String> venues) {
        var id = UUID.nameUUIDFromBytes((s.id().id() + "/" + n.equipment()).getBytes(StandardCharsets.UTF_8));
        var place = place(s) != null && venues.containsKey(place(s)) ? place(s) : null;
        return new EquipmentEntry(id, n.equipment(), Instant.now(), s.state().slot().dow(), null,
                new EquipmentChange(EquipmentChange.Kind.USED, place, null, n.forPeople(came(s)), null, null, null),
                place == null ? s.state().location().name() : venues.get(place), null, null, null,
                new EquipmentUse(s.id().id(), s.articleId().id(), s.state().title()), null);
    }

    public Uni<Usage> usage(UUID id, LocalDate from, LocalDate to) {
        return equipment.findOne(id).onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Equipment", id))
                .flatMap(e -> equipment.uses(id, from, to)).map(uses -> {
                    var inSessions = uses.stream().filter(u -> u.use() != null).toList();
                    return new Usage(from, to, inSessions.size(), pieces(uses), uses.size() - inSessions.size(),
                            group(uses, u -> u.change().place(), EquipmentEntry::placeName),
                            group(inSessions, u -> u.use().article(), u -> u.use().title()));
                });
    }

    /** By id, under the latest name. */
    private static List<Uses> group(List<EquipmentEntry> uses, Function<EquipmentEntry, UUID> by, Function<EquipmentEntry, String> name) {
        var groups = new LinkedHashMap<UUID, List<EquipmentEntry>>();
        uses.forEach(u -> groups.computeIfAbsent(by.apply(u), k -> new ArrayList<>()).add(u));
        return groups.entrySet().stream().map(g -> new Uses(g.getKey(), g.getKey() == null ? null : name.apply(g.getValue().getLast()),
                        (int) g.getValue().stream().filter(u -> u.use() != null).count(), pieces(g.getValue())))
                .sorted(Comparator.comparingInt(Uses::pieces).reversed()).toList();
    }

    private static int pieces(List<EquipmentEntry> uses) {
        return uses.stream().mapToInt(u -> u.change().quantity()).sum();
    }

    private Uni<List<Session>> between(LocalDate from, LocalDate to) {
        return sessions.findByCriteria(Map.of("day", List.of(AttributeFilter.greaterThanOrEqual(from), AttributeFilter.lessThanOrEqual(to))));
    }

    private static Map<UUID, Equipment> byId(List<Equipment> all) {
        return all.stream().collect(Collectors.toMap(Equipment::id, e -> e, (a, b) -> a, HashMap::new));
    }

    private static EquipmentNeeds of(List<EquipmentNeeds> all, ArticleId article) {
        return all.stream().filter(n -> n.article().equals(article)).findFirst().orElse(new EquipmentNeeds(article, List.of()));
    }

    private static int usable(Equipment e, UUID place) {
        return e.stock().entrySet().stream().filter(s -> s.getKey().health().usable() && Objects.equals(s.getKey().place(), place))
                .mapToInt(Map.Entry::getValue).sum();
    }

    private static UUID place(Session s) {
        return s.state().venue() == null ? null : s.state().venue().id();
    }

    private static boolean runsAt(Session s, LocalTime at) {
        return !s.state().slot().start().isAfter(at) && s.state().slot().stop().isAfter(at);
    }

    /** Those with a seat. */
    private static List<Booking> seated(Session s) {
        return s.bookings().stream().filter(b -> b.status() != Booking.Status.WAITING).toList();
    }

    /** An appointment's client comes with companions; remotely, nobody uses the business's equipment. */
    private static int people(Session s, int seats) {
        if (!s.isAppointment()) return seats;
        return s.appointment().format() == Format.REMOTE || seats == 0 ? 0 : s.appointment().people();
    }

    private static int booked(Session s) {
        return people(s, seated(s).size());
    }

    private static int ifFull(Session s) {
        var most = s.state().quota().max();
        return people(s, most == null ? seated(s).size() : most);
    }

    private static int came(Session s) {
        return people(s, (int) seated(s).stream().filter(b -> b.attendance() != Booking.Attendance.NO_SHOW).count());
    }

    private static boolean tookPlace(Session s) {
        var least = s.state().quota().min();
        return least == null || seated(s).size() >= least;
    }
}
