package ch.obya.pta.booking.domain.repository;

import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;

/** Instructors leading sessions, each business its own. */
public interface InstructorRepository {

    /** The instructor, or a null item when unknown. */
    Uni<Instructor> findOne(InstructorId id);

    Uni<List<Instructor>> findAll();

    /** The instructor the platform account is, in this business, or a null item. */
    Uni<Instructor> findByAccount(String account);

    /** Registers or changes the instructor; {@code account} the coach's platform account, if any. */
    Uni<Void> save(Instructor instructor, String account);

    /** True when the instructor was there. The sessions they lead keep naming them. */
    Uni<Boolean> remove(InstructorId id);

    /** An instructor of some business. */
    record Engagement(String business, Instructor instructor) {
    }

    /** The instructors the platform account is, across businesses: where the coach coaches. */
    Uni<java.util.List<Engagement>> engagementsOf(String account);
}
