package ch.obya.pta.booking.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.application.BookingService;
import ch.obya.pta.booking.application.ClosureService;
import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.vo.ParticipantId;

/**
 * A participant's view of their bookings.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/participants")
public class ParticipantResource {

    @Inject
    SessionRepository sessionRepository;
    @Inject
    BookingService bookingService;
    @Inject
    ClosureService closures;

    /**
     * Sessions from {@code from} (default today) where the participant is booked, pre-booked or on the waiting list,
     * in chronological order; each tells the participant's booking status.
     */
    @GET
    @Path("/{id}/bookings")
    public Uni<List<SessionDto>> bookings(@RestPath UUID id, @RestQuery LocalDate from) {
        var participant = new ParticipantId(id);
        return sessionRepository.findBookedBy(participant, Optional.ofNullable(from).orElseGet(LocalDate::now))
                .map(sessions -> sessions.stream().map(s -> SessionDto.from(s, participant)).toList());
    }

    /**
     * A booking to come that closing the account cancels.
     *
     * @param article      the session's, whose name may be its title
     * @param subscription what paid, or was to pay, for it; absent when paid online
     * @param given        what comes back: PASS (the session, on their pass), PAYMENT (refunded), NOT_CHARGED (they waited, or it
     *                     was not confirmed yet), TOO_LATE (nothing: the course's deadline is over)
     */
    public record LostBooking(UUID session, UUID article, UUID subscription, String title, LocalDateTime start, LocalDateTime stop, Session.Return given) {
        static LostBooking from(ClosureService.Lost lost) {
            var slot = lost.session().state().slot();
            return new LostBooking(lost.session().id().id(), lost.session().articleId().id(),
                    lost.subscription() == null ? null : lost.subscription().id(), lost.session().state().title(), lost.session().startsAt(),
                    LocalDateTime.of(slot.dow(), slot.stop()), lost.given());
        }
    }

    /** @param before what they booked since stays; default: now */
    public record ClosureInput(Instant before) {
    }

    /** What closing the participant's account now would cancel, in chronological order. */
    @GET
    @Path("/{id}/closure")
    public Uni<List<LostBooking>> wouldLose(@RestPath UUID id) {
        return closures.wouldLose(new ParticipantId(id)).map(all -> all.stream().map(LostBooking::from).toList());
    }

    /**
     * The participant's account is closed (pta-customer): cancels their bookings to come, and answers them. Asked again,
     * it finds nothing more to cancel.
     */
    @POST
    @Path("/{id}/closure")
    @Consumes("application/json")
    public Uni<List<LostBooking>> close(@RestPath UUID id, ClosureInput input) {
        return closures.close(new ParticipantId(id), input == null || input.before() == null ? Instant.now() : input.before())
                .map(all -> all.stream().map(LostBooking::from).toList());
    }

    /**
     * The participant closed their account long ago (pta-customer): where they lived, and what was noted on their
     * appointments, is erased; the sessions stay. Asked again, nothing changes.
     */
    @POST
    @Path("/{id}/erasure")
    @ResponseStatus(204)
    @APIResponse(responseCode = "204", description = "Forgotten")
    public Uni<Void> forget(@RestPath UUID id) {
        return closures.forget(new ParticipantId(id));
    }

    /** The ids of the subscriptions paying for the participant's bookings to come, confirmed or not. */
    @GET
    @Path("/{id}/reserved-subscriptions")
    public Uni<List<UUID>> reservedSubscriptions(@RestPath UUID id) {
        return bookingService.reservedBy(new ParticipantId(id))
                .map(ids -> ids.stream().map(s -> s.id()).toList());
    }
}
