package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.mutiny.sqlclient.SqlClient;
import io.vertx.mutiny.sqlclient.Tuple;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SeriesId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.infrastructure.messaging.BookingEventMessage;
import ch.obya.pta.booking.infrastructure.messaging.NatsEventPublisher;
import ch.obya.pta.booking.infrastructure.messaging.postgresql.PgOutbox;
import ch.obya.pta.common.domain.entity.Entity;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * Sessions in PostgreSQL: a session and its bookings are one row, a JSONB document (pta-storage). A save writes only
 * if the session is still at the version read (optimistic locking), so a session changed by a concurrent booking is
 * never silently overwritten: such a save fails with {@link BookingProblem#ConcurrentModification}. Every statement
 * names the current business. What happened to a session is written to the outbox in the same transaction, then sent: an
 * interruption in between leaves it to the relay. The MongoDB adapter replaces it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgSessionRepository implements SessionRepository {

    static final String CHRONOLOGICAL = "data->>'day', data->>'startTime', id";

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    @Inject
    PgOutbox outbox;

    @Inject
    NatsEventPublisher publisher;

    private Documents<SessionDocument> sessions;

    @PostConstruct
    void init() {
        sessions = new Documents<>(pool, json, "booking", "session", SessionDocument.class);
    }

    /** The table, for the seeds (PgRegistry): through a method, the bean being a proxy. */
    Documents<SessionDocument> documents() {
        return sessions;
    }

    @Override
    public Uni<Session> findOne(SessionId id) {
        return sessions.findVersioned(business(), id.id().toString()).onItem().ifNotNull().transform(PgSessionRepository::toDomain);
    }

    @Override
    public Uni<List<Session>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        var conditions = new ArrayList<Where>();
        criteria.forEach((name, filters) -> filters.forEach(f -> conditions.add(condition(name, f))));
        return list(Where.every(conditions));
    }

    @Override
    public Uni<List<Session>> findAll() {
        return list(Where.all());
    }

    @Override
    public Uni<List<Session>> findExpiredHolds(Instant now) {
        return list(expiredHolds(now));
    }

    @Override
    public Uni<List<Session>> findHeldFor(ParticipantId participant) {
        return list(Where.of("data->>'heldFor' = ? and jsonb_array_length(coalesce(data->'bookings', '[]'::jsonb)) = 0", participant.id().toString()));
    }

    @Override
    public Uni<List<Session>> findInAgendaOf(InstructorId instructor, LocalDate from, LocalDate to) {
        return list(Where.of("(data->>'day')::date >= ? and (data->>'day')::date <= ?", from, to)
                .and(Where.of("data->>'instructorId' = ?", instructor.id().toString())));
    }

    @Override
    public Uni<List<Session>> findBookedBy(ParticipantId participant, LocalDate from) {
        return list(Where.of("data->'bookings' @> ?::text::jsonb", "[{\"participantId\":\"" + participant.id() + "\"}]")
                .and(Where.of("(data->>'day')::date >= ?", from)));
    }

    @Override
    public Uni<List<Session>> findInSeries(SeriesId series, LocalDate from) {
        return list(Where.of("data->>'seriesId' = ?", series.id().toString()).and(Where.of("(data->>'day')::date >= ?", from)));
    }

    /** In one transaction (pta-storage writes one document at a time): a session changed meanwhile undoes them all. */
    @Override
    public Uni<Void> saveAll(List<Session> all, Collection<Event> events) {
        if (all.isEmpty()) return Uni.createFrom().voidItem();
        // the current business, read now: the transaction's work may run out of the request's scope
        var business = business();
        return told(business, events, tx -> Multi.createFrom().iterable(all)
                        .onItem().transformToUniAndConcatenate(session -> write(tx, business, session))
                        .collect().last().replaceWithVoid(),
                () -> all.forEach(session -> {
                    if (session instanceof SessionDocument.Loaded loaded) loaded.version++;
                }));
    }

    @Override
    public Uni<Void> save(Session session, Collection<Event> events) {
        return saveAll(List.of(session), events);
    }

    /** The change and what it is to tell in one transaction; once both are saved, {@code saved}, then the telling. */
    private Uni<Void> told(String business, Collection<Event> events, Function<SqlClient, Uni<Void>> change, Runnable saved) {
        var messages = BookingEventMessage.of(events, business);
        return pool.withTransaction(tx -> change.apply(tx).call(() -> outbox.keep(tx, messages)))
                .invoke(saved)
                .call(() -> publisher.announce(messages));
    }

    private Uni<Integer> write(SqlClient tx, String business, Session session) {
        var id = session.id().id().toString();
        var data = json.writeValueAsString(
                new SessionDocument().set(session.id(), session.articleId(), session.state()).appointment(session.appointment()));
        var written = session instanceof SessionDocument.Loaded loaded
                ? tx.preparedQuery("update booking.session set version = version + 1, data = $4::text::jsonb, updated_at = now()"
                        + " where tenant_id = $1 and id = $2 and version = $3").execute(Tuple.of(business, id, loaded.version, data))
                : tx.preparedQuery("insert into booking.session (id, tenant_id, version, data, updated_at)"
                        + " values ($1, $2, 1, $3::text::jsonb, now()) on conflict (id) do nothing").execute(Tuple.of(id, business, data));
        return written.map(rows -> {
            if (rows.rowCount() != 1) throw (RuntimeException) BookingProblem.ConcurrentModification.toException(id).get();
            return rows.rowCount();
        });
    }

    /** In one transaction: a session changed meanwhile (booked, say) keeps them all. */
    @Override
    public Uni<Void> removeAll(List<Session> all, Collection<Event> events) {
        if (all.isEmpty()) return Uni.createFrom().voidItem();
        var business = business();
        return told(business, events, tx -> Multi.createFrom().iterable(all)
                .onItem().transformToUniAndConcatenate(session -> {
                    var id = session.id().id().toString();
                    return tx.preparedQuery("delete from booking.session where tenant_id = $1 and id = $2 and version = $3")
                            .execute(Tuple.of(business, id, ((SessionDocument.Loaded) session).version))
                            .invoke(rows -> {
                                if (rows.rowCount() != 1) throw (RuntimeException) BookingProblem.ConcurrentModification.toException(id).get();
                            });
                })
                .collect().last().replaceWithVoid(), () -> {
                });
    }

    @Override
    public Uni<List<String>> tenantsWithExpiredHolds(Instant now) {
        return sessions.tenantsWhere(expiredHolds(now));
    }

    /**
     * Creates or updates a session. The article reference is not part of {@link Session.State}, hence the whole
     * aggregate is required to create a new session.
     */
    @Override
    public Uni<SessionId> save(Entity<Session, SessionId, Session.State> entity) {
        var session = (Session) entity;
        var id = session.id().id().toString();
        var document = new SessionDocument().set(session.id(), session.articleId(), session.state()).appointment(session.appointment());
        Uni<Long> read = session instanceof SessionDocument.Loaded loaded
                ? Uni.createFrom().item(loaded.version)
                : sessions.findVersioned(business(), id).map(v -> v == null ? 0L : v.version());
        return read.flatMap(version -> write(id, document, version))
                .invoke(version -> {
                    if (session instanceof SessionDocument.Loaded loaded) loaded.version = version;
                })
                .replaceWith(session.id());
    }

    /** Updates the state of an existing session; what made it an appointment stays. */
    @Override
    public Uni<SessionId> save(SessionId id, Session.State state) {
        var key = id.id().toString();
        return sessions.findVersioned(business(), key)
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Session", id.id()))
                .flatMap(found -> {
                    var stored = found.data();
                    var document = new SessionDocument().set(id, new ArticleId(UUID.fromString(stored.articleId)), state);
                    document.format = stored.format;
                    document.people = stored.people;
                    document.meetingUrl = stored.meetingUrl;
                    document.heldFor = stored.heldFor;
                    document.heldUntil = stored.heldUntil;
                    return write(key, document, found.version());
                })
                .replaceWith(id);
    }

    @Override
    public Uni<Void> remove(SessionId id) {
        return sessions.delete(business(), id.id().toString()).replaceWithVoid();
    }

    /** Writes the session read at {@code version} (0: new); fails if it changed since. The version written. */
    private Uni<Long> write(String id, SessionDocument document, long version) {
        return sessions.putIfVersion(business(), id, document, version).map(written -> {
            if (!written) throw (RuntimeException) BookingProblem.ConcurrentModification.toException(id).get();
            return version + 1;
        });
    }

    private static Where expiredHolds(Instant now) {
        return Where.of("(data->>'heldUntil')::timestamptz < ? and jsonb_array_length(coalesce(data->'bookings', '[]'::jsonb)) = 0",
                now.atOffset(ZoneOffset.UTC));
    }

    private Uni<List<Session>> list(Where where) {
        return sessions.listVersioned(business(), where, CHRONOLOGICAL)
                .map(l -> l.stream().map(PgSessionRepository::toDomain).toList());
    }

    private static Session toDomain(Documents.Versioned<SessionDocument> v) {
        v.data().id = v.id();
        return v.data().toDomain(v.version());
    }

    private String business() {
        return tenant.current().value();
    }

    /** An attribute filter as SQL: the attribute's expression is ours, the value is bound. */
    private static Where condition(String attribute, AttributeFilter filter) {
        var expression = switch (attribute) {
            case "id" -> "id";
            case "day" -> "(data->>'day')::date";
            case "articleId", "title", "location", "instructorId" -> "data->>'" + attribute + "'";
            default -> throw new IllegalArgumentException("Unknown attribute: " + attribute);
        };
        var comparison = switch (filter.operator()) {
            case EQUALS -> "=";
            case NOT_EQUALS -> "<>";
            case GREATER_THAN -> ">";
            case GREATER_THAN_EQUALS -> ">=";
            case LESS_THAN -> "<";
            case LESS_THAN_EQUALS -> "<=";
            case LIKE -> "like";
        };
        return Where.compare(expression, comparison, SessionDocument.toParameter(filter.value()));
    }
}
