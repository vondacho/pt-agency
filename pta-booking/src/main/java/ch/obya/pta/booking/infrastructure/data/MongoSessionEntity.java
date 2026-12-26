package ch.obya.pta.booking.infrastructure.data;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bson.codecs.pojo.annotations.BsonId;
import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.entity.Booking;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.BookingId;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Location;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import ch.obya.pta.booking.domain.vo.VenueId;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.util.search.AttributeFilter;

/**
 * A session with its bookings: one document, so that a booking and the session's seats are saved atomically.
 * Its id is the session's (a UUID, as a string); {@code version} detects concurrent changes (optimistic locking).
 */
@MongoEntity(collection = "session")
public class MongoSessionEntity extends ReactivePanacheMongoEntityBase {

    static final Bson CHRONOLOGICAL = Sorts.ascending("day", "startTime");

    @BsonId
    public String id;
    /** The business the session belongs to. */
    public String tenantId;
    public String articleId;
    public String title;
    public LocalDate day;
    public LocalTime startTime;
    public LocalTime stopTime;
    public Integer durationMinutes;
    public String location;
    public Integer quotaMin;
    public Integer quotaMax;
    public String instructorId;
    public String venueId;
    public String note;
    /** the series it was scheduled with, if any */
    public String seriesId;
    /** set for an appointment booked in a free slot of the instructor */
    public ch.obya.pta.booking.domain.vo.Format format;
    public Integer people;
    public String meetingUrl;
    /** a hold: for whom, until when */
    public String heldFor;
    public java.time.Instant heldUntil;
    public long version;
    public List<BookingDocument> bookings = new ArrayList<>();

    /** A participant's booking of the session; {@code bookedAt} orders the waiting list (first in, first out). */
    public static class BookingDocument {
        public String participantId;
        public String subscriptionId;
        public Booking.Status status;
        public java.time.Instant bookedAt;
        /** pta-invoicing's order, for a seat paid online */
        public String payment;
        /** whether the participant came, once told */
        public Booking.Attendance attendance;
    }

    /** A session read from the database: it remembers the version it was read at. */
    static final class Loaded extends Session {
        long version;

        Loaded(SessionId id, ArticleId articleId, String title, TimeSlot slot, Location location, Quota quota,
               java.util.Set<Booking> bookings, InstructorId instructor, VenueId venue, String note,
               ch.obya.pta.booking.domain.vo.Appointment appointment, long version) {
            super(id, articleId, title, slot, location, quota, bookings, instructor, venue, note, appointment);
            this.version = version;
        }
    }

    static Bson bookedBy(UUID participant, LocalDate from) {
        return Filters.and(Filters.eq("bookings.participantId", participant.toString()), Filters.gte("day", from));
    }

    static Bson byCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoCriteria.filter(criteria, MongoSessionEntity::toDataField, MongoSessionEntity::toParameter);
    }

    private static Object toParameter(Object value) {
        return switch (value) {
            case SessionId id -> id.id().toString();
            case ArticleId id -> id.id().toString();
            case UUID id -> id.toString();
            case Location location -> location.name();
            default -> value;
        };
    }

    private static String toDataField(String name) {
        return switch (name) {
            case "id" -> "_id";
            case "articleId", "title", "day", "location", "instructorId" -> name;
            default -> throw new IllegalArgumentException("Unknown attribute: " + name);
        };
    }

    Session toDomain() {
        var sessionId = new SessionId(UUID.fromString(id));
        var session = new Loaded(
                sessionId,
                new ArticleId(UUID.fromString(articleId)),
                title,
                new Session.TimeSlot(day, startTime, stopTime, Duration.ofMinutes(durationMinutes)),
                new Location(location),
                new Quota(quotaMin, quotaMax),
                bookings.stream().map(b -> Booking.of(
                                new BookingId(sessionId, new ParticipantId(UUID.fromString(b.participantId))),
                                b.subscriptionId == null ? null : new SubscriptionId(UUID.fromString(b.subscriptionId)),
                                b.status, b.bookedAt, b.payment, b.attendance))
                        .sorted(java.util.Comparator.comparing(Booking::bookedAt))
                        .collect(Collectors.toCollection(java.util.LinkedHashSet::new)),
                instructorId == null ? null : new InstructorId(UUID.fromString(instructorId)),
                venueId == null ? null : new VenueId(UUID.fromString(venueId)),
                note,
                format == null ? null : new ch.obya.pta.booking.domain.vo.Appointment(format, people == null ? 1 : people, meetingUrl,
                        heldFor == null ? null : new ParticipantId(UUID.fromString(heldFor)), heldUntil),
                version);
        return seriesId == null ? session : session.inSeries(new ch.obya.pta.booking.domain.vo.SeriesId(UUID.fromString(seriesId)));
    }

    /** Sessions where the instructor may be busy between the days: theirs, and those without an instructor. */
    static Bson agendaOf(InstructorId instructor, LocalDate from, LocalDate to) {
        return Filters.and(Filters.gte("day", from), Filters.lte("day", to),
                Filters.or(Filters.eq("instructorId", instructor.id().toString()), Filters.eq("instructorId", null)));
    }

    /** Copies the appointment, for a session that is one. */
    MongoSessionEntity appointment(ch.obya.pta.booking.domain.vo.Appointment appointment) {
        this.format = appointment == null ? null : appointment.format();
        this.people = appointment == null ? null : appointment.people();
        this.meetingUrl = appointment == null ? null : appointment.meetingUrl();
        this.heldFor = appointment == null || appointment.heldFor() == null ? null : appointment.heldFor().id().toString();
        this.heldUntil = appointment == null ? null : appointment.heldUntil();
        return this;
    }

    MongoSessionEntity set(SessionId id, ArticleId articleId, Session.State state) {
        this.id = id.id().toString();
        this.articleId = articleId.id().toString();
        this.title = state.title();
        this.day = state.slot().dow();
        this.startTime = state.slot().start();
        this.stopTime = state.slot().stop();
        this.durationMinutes = (int) state.slot().duration().toMinutes();
        this.location = state.location().name();
        this.quotaMin = state.quota().min();
        this.quotaMax = state.quota().max();
        this.instructorId = state.instructor() == null ? null : state.instructor().id().toString();
        this.venueId = state.venue() == null ? null : state.venue().id().toString();
        this.note = state.note();
        this.seriesId = state.series() == null ? null : state.series().id().toString();
        this.bookings = state.bookings().stream().sorted(java.util.Comparator.comparing(Booking::bookedAt)).map(b -> {
            var document = new BookingDocument();
            document.participantId = b.id().participant().id().toString();
            document.subscriptionId = b.subscription() == null ? null : b.subscription().id().toString();
            document.payment = b.payment();
            document.status = b.status();
            document.bookedAt = b.bookedAt();
            document.attendance = b.attendance();
            return document;
        }).collect(Collectors.toCollection(ArrayList::new));
        return this;
    }
}
