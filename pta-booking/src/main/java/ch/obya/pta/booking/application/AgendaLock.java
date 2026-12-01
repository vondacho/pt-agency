package ch.obya.pta.booking.application;

import java.time.LocalDate;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.vo.InstructorId;

/**
 * Serialises the appointments of an instructor's day: read the day's version, check the slot is free, then claim the
 * day at that version. A claim made meanwhile by another booking of the same day makes this one fail with
 * {@code SlotNotFree}, so two clients never get overlapping slots.
 */
public interface AgendaLock {

    /** The day's current version (0 for a day never claimed). */
    Uni<Long> version(InstructorId instructor, LocalDate day);

    /** Claims the day if it is still at {@code version}; fails with {@code SlotNotFree} otherwise. */
    Uni<Void> claim(InstructorId instructor, LocalDate day, long version);
}
