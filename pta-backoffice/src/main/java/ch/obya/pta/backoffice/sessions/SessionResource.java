package ch.obya.pta.backoffice.sessions;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.backoffice.Problems;
import ch.obya.pta.backoffice.customers.CustomerClient;

/** The sessions: a period's planning, and each session with its values and bookings; schedule, change, cancel. */
@Path("/")
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
public class SessionResource {

    static final String UNAVAILABLE = "The sessions are temporarily unavailable.";

    /** A session with the values of its form and its bookings. */
    public record SessionView(BookingClient.Session session, UUID articleId, UUID instructorId, UUID venueId, String note,
                              List<BookingRow> bookings) {
    }

    /**
     * @param status   DONE (seat booked), PREBOOKED (until the minimum is reached), WAITING (waiting list)
     * @param bookedAt when the participant booked
     * @param position on the waiting list, 1 being the next to get a seat; null for a seat
     */
    public record BookingRow(UUID participantId, String participantName, String status, java.time.Instant bookedAt,
                             Integer position) {
    }

    @RestClient
    BookingClient booking;

    @RestClient
    CustomerClient customers;

    /** The sessions from {@code from} (default today) to {@code to} (default a week later), in chronological order. */
    @GET
    @Path("/sessions")
    public Uni<List<BookingClient.Session>> list(@RestQuery LocalDate from, @RestQuery LocalDate to) {
        var start = from == null ? LocalDate.now() : from;
        var end = to == null ? start.plusDays(6) : to;
        if (end.isBefore(start)) {
            return Uni.createFrom().failure(Problems.problem(400, "The end of the period cannot be before its start."));
        }
        return booking.sessions(start, end)
                .map(list -> list.stream()
                        .sorted(Comparator.comparing(BookingClient.Session::day).thenComparing(BookingClient.Session::start))
                        .toList())
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @GET
    @Path("/sessions/{id}")
    public Uni<SessionView> get(@RestPath UUID id) {
        return booking.details(id)
                .flatMap(details -> booking.bookings(id)
                        .flatMap(bookings -> participantNames().map(names -> view(details, bookings, names))))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @POST
    @Path("/sessions")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<BookingClient.Session> create(BookingClient.SessionInput input) {
        if (input == null || input.articleId() == null) {
            return Uni.createFrom().failure(Problems.problem(400, "Choose the session's article."));
        }
        return Uni.createFrom().deferred(() -> booking.create(checked(input)))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @PUT
    @Path("/sessions/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<BookingClient.Session> update(@RestPath UUID id, BookingClient.SessionInput input) {
        return Uni.createFrom().deferred(() -> booking.update(id, checked(input)))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    /** Cancels the session: it is removed with its bookings. */
    @DELETE
    @Path("/sessions/{id}")
    @ResponseStatus(204)
    public Uni<Void> remove(@RestPath UUID id) {
        return booking.remove(id).onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @GET
    @Path("/instructors")
    public Uni<List<BookingClient.Instructor>> instructors() {
        return booking.instructors().onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @GET
    @Path("/venues")
    public Uni<List<BookingClient.Venue>> venues() {
        return booking.venues().onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    private static BookingClient.SessionInput checked(BookingClient.SessionInput input) {
        if (input == null || input.title() == null || input.title().isBlank() || input.day() == null
                || input.start() == null || input.stop() == null || input.location() == null || input.location().isBlank()) {
            throw Problems.problem(400, "Title, day, start, end and location are required.");
        }
        if (!input.stop().isAfter(input.start())) {
            throw Problems.problem(400, "The session must end after it starts.");
        }
        if (input.minSeats() != null && input.maxSeats() != null && input.minSeats() > input.maxSeats()) {
            throw Problems.problem(400, "The minimum of participants cannot exceed the maximum.");
        }
        return new BookingClient.SessionInput(input.articleId(), input.title().trim(), input.day(), input.start(), input.stop(),
                input.location().trim(), input.minSeats(), input.maxSeats(), input.instructorId(), input.venueId(),
                input.note() == null || input.note().isBlank() ? null : input.note().trim());
    }

    /** Participant id → name; empty when pta-customer cannot answer, so that the bookings stay listed. */
    private Uni<Map<UUID, String>> participantNames() {
        return customers.customers()
                .map(list -> list.stream().filter(c -> c.id() != null)
                        .collect(Collectors.toMap(c -> c.id().id(),
                                c -> (text(c.firstName()) + " " + text(c.lastName())).trim(), (a, b) -> a)))
                .onFailure().recoverWithItem(Map.of());
    }

    private static SessionView view(BookingClient.SessionDetails details, List<BookingClient.Booking> bookings, Map<UUID, String> names) {
        // seats by name, then the waiting list in its order (first in, first out)
        var seats = bookings.stream().filter(b -> !"WAITING".equals(b.status()))
                .map(b -> row(b, names, null))
                .sorted(Comparator.comparing((BookingRow b) -> order(b.status()))
                        .thenComparing(b -> b.participantName() == null ? "" : b.participantName()));
        var waiting = bookings.stream().filter(b -> "WAITING".equals(b.status()))
                .sorted(Comparator.comparing(BookingClient.Booking::bookedAt, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
        var queue = java.util.stream.IntStream.range(0, waiting.size()).mapToObj(i -> row(waiting.get(i), names, i + 1));
        var rows = java.util.stream.Stream.concat(seats, queue).toList();
        return new SessionView(details.session(), details.articleId(),
                details.instructor() == null ? null : details.instructor().id(),
                details.venue() == null ? null : details.venue().id(), details.note(), rows);
    }

    private static BookingRow row(BookingClient.Booking b, Map<UUID, String> names, Integer position) {
        var participant = b.participant() == null ? null : b.participant().id();
        return new BookingRow(participant, names.get(participant), b.status(), b.bookedAt(), position);
    }

    private static int order(String status) {
        return switch (status == null ? "" : status) {
            case "DONE" -> 0;
            case "PREBOOKED" -> 1;
            default -> 2;
        };
    }

    private static String text(CustomerClient.Content content) {
        return content == null || content.content() == null ? "" : content.content();
    }
}
