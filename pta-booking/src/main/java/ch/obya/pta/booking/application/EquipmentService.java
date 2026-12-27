package ch.obya.pta.booking.application;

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
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.EquipmentChange;
import ch.obya.pta.booking.domain.vo.EquipmentEntry;
import ch.obya.pta.booking.domain.vo.EquipmentEntry.By;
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

    public record Registered(Equipment equipment, boolean added) {
    }

    /** By name; the archived ones too. */
    public Uni<List<Equipment>> all() {
        return equipment.findAll();
    }

    public Uni<Equipment> one(UUID id) {
        return equipment.findOne(id).onItem().ifNull().failWith(unknown(id));
    }

    /** Registers a kind of equipment, or changes its name, its note or whether it is archived; its counts stay. */
    public Uni<Registered> describe(UUID id, String name, String note, boolean archived) {
        return equipment.change(id, e -> new Changed(e.describe(name, note, archived), null)).flatMap(changed -> {
            if (changed != null) return Uni.createFrom().item(new Registered(changed, false));
            var added = Equipment.of(id, name, note);
            return equipment.add(added).map(done -> {
                if (!done) throw unknown(id).get(); // another business's
                return new Registered(added, true);
            });
        });
    }

    /**
     * Makes a change and writes it down.
     *
     * @param day when it was used (null: today); any other change is written on the day it is told
     */
    public Uni<Equipment> change(UUID id, EquipmentChange change, LocalDate day, By by, String note) {
        var today = LocalDate.now();
        if (day != null && (change.kind() != EquipmentChange.Kind.USED && !day.equals(today) || day.isAfter(today))) {
            return Uni.createFrom().failure(BookingProblem.EquipmentInvalid.toException("only a use has a day of its own, today or before").get());
        }
        return venue(change.place()).flatMap(place -> venue(change.toPlace()).flatMap(to ->
                equipment.change(id, e -> new Changed(e.with(change), new EquipmentEntry(UUID.randomUUID(), id, Instant.now(),
                        day == null ? today : day, by, change, nameOf(place), nameOf(to), before(e, change), note)))))
                .onItem().ifNull().failWith(unknown(id));
    }

    /** The latest lines first. */
    public Uni<List<EquipmentEntry>> history(UUID id, int most) {
        return one(id).flatMap(e -> equipment.history(id, most));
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
                            var move = new EquipmentChange(EquipmentChange.Kind.MOVED, venue.id(), h, there, null, null, null);
                            return new Changed(now.with(move), new EquipmentEntry(UUID.randomUUID(), e.id(), Instant.now(),
                                    LocalDate.now(), null, move, name, null, null, null));
                        })))
                .collect().asList().replaceWithVoid());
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

    private static java.util.function.Supplier<ch.obya.pta.common.domain.util.Problem.Exception> unknown(UUID id) {
        return CommonProblem.EntityNotFound.toException("Equipment", id);
    }
}
