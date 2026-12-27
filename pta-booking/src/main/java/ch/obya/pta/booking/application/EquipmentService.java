package ch.obya.pta.booking.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Equipment;
import ch.obya.pta.booking.domain.aggregate.Equipment.Health;
import ch.obya.pta.booking.domain.aggregate.Equipment.Slot;
import ch.obya.pta.booking.domain.repository.EquipmentRepository;
import ch.obya.pta.booking.domain.repository.EquipmentRepository.Changed;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.domain.vo.EquipmentEntry.By;
import ch.obya.pta.booking.domain.vo.EquipmentPurchase;
import ch.obya.pta.booking.domain.vo.EquipmentReport;
import ch.obya.pta.booking.domain.vo.EquipmentUse;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;
import ch.obya.pta.common.domain.util.CommonProblem;

/** The equipment the business owns: how many, where, in what health, and what happened to it. */
@ApplicationScoped
public class EquipmentService {

    @Inject
    EquipmentRepository equipment;

    @Inject
    VenueRepository venues;

    @Inject
    SessionRepository sessions;

    public record Registered(Equipment equipment, boolean added) {
    }

    /** By name; the archived ones too. */
    public Uni<List<Equipment>> all() {
        return equipment.findAll();
    }

    public Uni<Equipment> one(UUID id) {
        return equipment.findOne(id).onItem().ifNull().failWith(unknown(id));
    }

    /**
     * What is said of a kind of equipment; null for the last three: as it is.
     *
     * @param lifeYears         zero: not told
     * @param maintenanceMonths zero: not planned
     */
    public record Described(String name, String note, boolean archived, Boolean labelled, Integer lifeYears, Integer maintenanceMonths) {
        Equipment of(Equipment e) {
            var known = e.description();
            var described = e.describe(new Equipment.Description(name, note, archived, labelled == null ? known.labelled() : labelled,
                    lifeYears == null ? known.lifeYears() : none(lifeYears)));
            return maintenanceMonths == null ? described : described.maintainedEvery(none(maintenanceMonths), LocalDate.now());
        }

        private static Integer none(Integer n) {
            return n == 0 ? null : n;
        }
    }

    /** Registers a kind of equipment, or changes what is said of it; its counts stay. */
    public Uni<Registered> describe(UUID id, Described as) {
        return equipment.change(id, e -> new Changed(as.of(e), null)).flatMap(changed -> {
            if (changed != null) return Uni.createFrom().item(new Registered(changed, false));
            var added = as.of(Equipment.of(id, as.name(), as.note()));
            return equipment.add(added).map(done -> {
                if (!done) throw unknown(id).get(); // another business's
                return new Registered(added, true);
            });
        });
    }

    /** When what is added was bought (null: today), and what one cost (null: not told). */
    public record Bought(LocalDate day, BigDecimal price) {
    }

    /**
     * Makes a change and writes it down.
     *
     * @param day    when it was used (null: today); any other change is written on the day it is told
     * @param bought for {@code ADDED}
     */
    public Uni<Equipment> change(UUID id, EquipmentChange change, LocalDate day, By by, String note, Bought bought) {
        var today = LocalDate.now();
        if (change.kind() == EquipmentChange.Kind.MAINTAINED) return invalid("maintenance is told on its own");
        if (day != null && (change.kind() != EquipmentChange.Kind.USED && !day.equals(today) || day.isAfter(today))) {
            return invalid("only a use has a day of its own, today or before");
        }
        var added = change.kind() == EquipmentChange.Kind.ADDED;
        if (bought != null && !added) return invalid("only what is added was bought");
        var purchase = added ? purchase(bought, change.quantity()) : null;
        return venue(change.place()).flatMap(place -> venue(change.toPlace()).flatMap(to ->
                equipment.change(id, e -> {
                    var changed = e.with(change, purchase);
                    var told = added ? change.of(changed.pieces().stream().map(Equipment.Piece::number).filter(n -> n >= e.nextNumber()).toList()) : change;
                    return new Changed(changed, new EquipmentEntry(UUID.randomUUID(), id, Instant.now(),
                            day == null ? today : day, by, told, nameOf(place), nameOf(to), before(e, change), note, null, null));
                })))
                .onItem().ifNull().failWith(unknown(id));
    }

    private static EquipmentPurchase purchase(Bought bought, int quantity) {
        var day = bought == null || bought.day() == null ? LocalDate.now() : bought.day();
        if (day.isAfter(LocalDate.now())) throw BookingProblem.EquipmentInvalid.toException("it was bought today or before").get();
        return new EquipmentPurchase(UUID.randomUUID(), day, bought == null ? null : bought.price(), quantity, quantity);
    }

    /** Tells when some of those of no known purchase were bought, and what one cost. */
    public Uni<Equipment> purchase(UUID id, int quantity, Bought bought) {
        var purchase = purchase(bought, quantity);
        return equipment.change(id, e -> new Changed(e.purchase(purchase), null)).onItem().ifNull().failWith(unknown(id));
    }

    /** Corrects when some were bought, and what one cost. */
    public Uni<Equipment> correct(UUID id, UUID purchase, Bought bought) {
        var corrected = purchase(bought, 1);
        return equipment.change(id, e -> new Changed(e.correct(purchase, corrected.bought(), corrected.price()), null))
                .onItem().ifNull().failWith(unknown(id));
    }

    /** All of it was maintained on the day (null: today). */
    public Uni<Equipment> maintained(UUID id, LocalDate day, By by, String note, BigDecimal cost) {
        var on = day == null ? LocalDate.now() : day;
        if (on.isAfter(LocalDate.now())) return invalid("it was maintained today or before");
        return equipment.change(id, e -> {
            if (e.total() == 0) throw BookingProblem.NotEnoughEquipment.toException(e.name(), 0).get();
            var change = new EquipmentChange(EquipmentChange.Kind.MAINTAINED, null, null, Math.min(e.total(), EquipmentChange.MOST), null, null, null);
            return new Changed(e.maintained(on), new EquipmentEntry(UUID.randomUUID(), id, Instant.now(), on, by, change, null, null, null, note, null, cost));
        }).onItem().ifNull().failWith(unknown(id));
    }

    /** The latest lines first; those of one piece by its number (null: all). */
    public Uni<List<EquipmentEntry>> history(UUID id, Integer piece, int most) {
        return one(id).flatMap(e -> equipment.history(id, piece, most));
    }

    /** One added by mistake: once something happened to it, it is archived instead. */
    public Uni<Void> remove(UUID id) {
        return one(id).flatMap(e -> equipment.remove(id)).invoke(removed -> {
            if (!removed) throw BookingProblem.EquipmentHasHistory.toException().get();
        }).replaceWithVoid();
    }

    /** What was at a venue that is no longer there has no fixed place any more. Asked again after a failure: does the rest. */
    public Uni<Void> leave(VenueId venue, String name) {
        return equipment.findAll().flatMap(all -> Multi.createFrom().iterable(all)
                .onItem().transformToMultiAndConcatenate(e -> Multi.createFrom().iterable(List.of(Health.values()))
                        .filter(h -> e.count(new Slot(venue.id(), h)) > 0)
                        .onItem().transformToUniAndConcatenate(h -> equipment.change(e.id(), now -> {
                            var there = now.count(new Slot(venue.id(), h));
                            if (there == 0) return new Changed(now, null);
                            var move = new EquipmentChange(EquipmentChange.Kind.MOVED, venue.id(), h, there, null, null, null,
                                    now.numbers(new Slot(venue.id(), h)));
                            return new Changed(now.with(move), new EquipmentEntry(UUID.randomUUID(), e.id(), Instant.now(),
                                    LocalDate.now(), null, move, name, null, null, null, null, null));
                        })))
                .collect().asList().replaceWithVoid());
    }

    /** What a coach found in a session: written down for the staff, no count changes. */
    public Uni<EquipmentReport> report(UUID id, UUID session, EquipmentReport.Problem problem, int quantity, String note, By by) {
        return sessions.findOne(new SessionId(session)).onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Session", session))
                .flatMap(s -> {
                    var state = s.state();
                    // a venue removed since still has its name in the session's place
                    return (state.venue() == null ? Uni.createFrom().<Venue>nullItem() : venues.findOne(state.venue()))
                            .map(venue -> new EquipmentReport(UUID.randomUUID(), id, new EquipmentUse(session, s.articleId().id(), state.title()),
                                    state.slot().dow(), venue == null ? null : venue.id().id(), venue == null ? state.location().name() : venue.name(),
                                    problem, quantity, note, by, Instant.now(), null));
                }).call(report -> equipment.report(report).invoke(known -> {
                    if (!known) throw unknown(id).get();
                }));
    }

    public Uni<List<EquipmentReport>> openReports() {
        return equipment.openReports();
    }

    /** Settles a report, once, with the change of the counts it leads to; no change: nothing was wrong. */
    public Uni<EquipmentReport> settle(UUID report, EquipmentChange change, By by, String note) {
        var settled = change == null ? EquipmentReport.Outcome.NOTHING : switch (change.kind()) {
            case HEALTH -> EquipmentReport.Outcome.HEALTH;
            case REMOVED -> EquipmentReport.Outcome.REMOVED;
            default -> throw BookingProblem.EquipmentInvalid.toException("a report is settled by a change of health, or by removing some").get();
        };
        return venue(change == null ? null : change.place()).flatMap(place -> equipment.settle(report,
                        new EquipmentReport.Settlement(settled, by, Instant.now()),
                        change == null ? null : e -> new Changed(e.with(change), new EquipmentEntry(UUID.randomUUID(), e.id(), Instant.now(), LocalDate.now(),
                                by, change, nameOf(place), null, null, note, null, null))))
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("EquipmentReport", report));
    }

    private static Integer before(Equipment e, EquipmentChange change) {
        return change.kind() == EquipmentChange.Kind.COUNTED ? e.count(new Slot(change.place(), change.health())) : null;
    }

    /** Null for no fixed place; fails when the venue is unknown. */
    private Uni<Venue> venue(UUID id) {
        return id == null ? Uni.createFrom().nullItem()
                : venues.findOne(new VenueId(id)).onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Venue", id));
    }

    private static String nameOf(Venue venue) {
        return venue == null ? null : venue.name();
    }

    private static <T> Uni<T> invalid(String why) {
        return Uni.createFrom().failure(BookingProblem.EquipmentInvalid.toException(why).get());
    }

    private static java.util.function.Supplier<ch.obya.pta.common.domain.util.Problem.Exception> unknown(UUID id) {
        return CommonProblem.EntityNotFound.toException("Equipment", id);
    }
}
