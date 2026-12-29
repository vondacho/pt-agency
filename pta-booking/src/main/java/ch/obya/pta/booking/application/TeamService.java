package ch.obya.pta.booking.application;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.repository.AvailabilityRepository;
import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.tenant.TenantContext;
import lombok.RequiredArgsConstructor;

/**
 * Coaches start and stop working for the business. Each step may be asked again after a failure: nobody becomes two
 * instructors, and what was left undone is done.
 */
@ApplicationScoped
@RequiredArgsConstructor
public class TeamService {

    private final InstructorRepository instructors;
    private final AvailabilityRepository availabilities;
    private final BookingService bookings;
    private final TenantContext tenant;

    /** @param started false: they worked for the business already, and nothing changed */
    public record Engaged(Instructor instructor, boolean started) {
    }

    /**
     * The platform account becomes an instructor of the business: the one given, who had no account yet; else who they
     * were here before they left; else a new one.
     */
    public Uni<Engaged> engage(String name, String account, InstructorId known) {
        return instructors.findByAccount(account).flatMap(current -> {
            if (current != null) {
                return known == null || known.equals(current.id()) ? Uni.createFrom().item(new Engaged(current, false))
                        : Uni.createFrom().failure(BookingProblem.AccountTaken.toException(current.id().id(), account).get());
            }
            return (known == null ? before(name, account) : withoutAccount(known))
                    .call(instructor -> instructors.save(instructor, account))
                    .map(instructor -> new Engaged(instructor, true));
        });
    }

    private Uni<Instructor> before(String name, String account) {
        return instructors.findFormer(account).map(former -> former == null
                // always the same for this account here: asked twice at once, it is still one instructor
                ? new Instructor(new InstructorId(UUID.nameUUIDFromBytes(("instructor:" + tenant.current().value() + ":" + account)
                        .getBytes(StandardCharsets.UTF_8))), name, null)
                : new Instructor(former.id(), name, former.bio()));
    }

    private Uni<Instructor> withoutAccount(InstructorId id) {
        return instructors.members()
                .map(all -> all.stream().filter(m -> m.instructor().id().equals(id)).findFirst().orElse(null))
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Instructor", id.id()))
                .map(member -> {
                    if (member.account() != null) throw (RuntimeException) BookingProblem.InstructorHasAccount.toException(id.id()).get();
                    return member.instructor();
                });
    }

    /** How many sessions would have nobody to lead them if the instructor left now. */
    public Uni<Integer> comingOf(InstructorId id) {
        return known(id).flatMap(x -> bookings.comingOf(id)).map(java.util.List::size);
    }

    /**
     * The instructor leaves: their account opens nothing of the business any more, they take no appointments, and
     * their sessions to come have nobody to lead them. How many. Those of the past keep their name.
     */
    public Uni<Integer> leave(InstructorId id) {
        return known(id)
                // first: nobody gives them another session meanwhile
                .call(x -> instructors.leave(id))
                .call(x -> availabilities.remove(id))
                .flatMap(x -> bookings.leaveWithoutInstructor(id));
    }

    private Uni<Instructor> known(InstructorId id) {
        return instructors.findOne(id).onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Instructor", id.id()));
    }
}
