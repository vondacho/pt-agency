package ch.obya.pta.booking.domain.repository;

import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;

/** Instructors leading sessions, each business its own. */
public interface InstructorRepository {

    /** The instructor, or a null item when unknown. */
    Uni<Instructor> findOne(InstructorId id);

    /** Those who work for the business. */
    Uni<List<Instructor>> findAll();

    /** With those who left: whom the sessions of the past name. */
    Uni<List<Instructor>> findEveryone();

    /** @param account the coach's platform account; null: they cannot sign in for this business yet */
    record Member(Instructor instructor, String account) {
    }

    /** Those who work for the business, with their account. */
    Uni<List<Member>> members();

    /** Who left the business and had this platform account, or a null item. */
    Uni<Instructor> findFormer(String account);

    /** The instructor no longer works for the business, and their account opens nothing of it; false when unknown. */
    Uni<Boolean> leave(InstructorId id);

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
