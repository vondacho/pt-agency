package ch.obya.pta.booking.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.aggregate.Session;
import ch.obya.pta.booking.domain.repository.SessionRepository;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.common.domain.entity.Entity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.util.search.AttributeFilter;

/**
 * Sessions in MongoDB. A session and its bookings are one document: a save replaces it only if its version is still
 * the one read (optimistic locking), so a session changed by a concurrent booking is never silently overwritten;
 * such a save fails with {@link BookingProblem#ConcurrentModification}. Every query is scoped to the current tenant.
 * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoSessionRepositoryAdapter implements SessionRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Session> findOne(SessionId id) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNotNull().transform(MongoSessionEntity::toDomain);
    }

    @Override
    public Uni<List<Session>> findByCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.filter(MongoSessionEntity.byCriteria(criteria)), MongoSessionEntity.CHRONOLOGICAL)
                .list().map(MongoSessionRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Session>> findAll() {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.filter(Filters.empty()), MongoSessionEntity.CHRONOLOGICAL)
                .list().map(MongoSessionRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Session>> findExpiredHolds(java.time.Instant now) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.filter(expiredHolds(now)))
                .list().map(MongoSessionRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Session>> findHeldFor(ParticipantId participant) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.filter(Filters.and(Filters.eq("heldFor", participant.id().toString()),
                        Filters.size("bookings", 0)))).list().map(MongoSessionRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Session>> findInAgendaOf(InstructorId instructor, LocalDate from, LocalDate to) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.filter(MongoSessionEntity.agendaOf(instructor, from, to)), MongoSessionEntity.CHRONOLOGICAL)
                .list().map(MongoSessionRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Session>> findBookedBy(ParticipantId participant, LocalDate from) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.filter(MongoSessionEntity.bookedBy(participant.id(), from)), MongoSessionEntity.CHRONOLOGICAL)
                .list().map(MongoSessionRepositoryAdapter::toDomain);
    }

    @Override
    public Uni<List<Session>> findInSeries(ch.obya.pta.booking.domain.vo.SeriesId series, LocalDate from) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.filter(Filters.and(Filters.eq("seriesId", series.id().toString()),
                        Filters.gte("day", from))), MongoSessionEntity.CHRONOLOGICAL)
                .list().map(MongoSessionRepositoryAdapter::toDomain);
    }

    /** One after the other: unlike PostgreSQL's, those saved before one that fails stay (no transaction here). */
    @Override
    public Uni<Void> saveAll(List<Session> sessions) {
        return io.smallrye.mutiny.Multi.createFrom().iterable(sessions)
                .onItem().transformToUniAndConcatenate(this::save).collect().last().replaceWithVoid();
    }

    /** One after the other, as {@link #saveAll}: those removed before one that fails stay so (no transaction here). */
    @Override
    public Uni<Void> removeAll(List<Session> sessions) {
        return io.smallrye.mutiny.Multi.createFrom().iterable(sessions)
                .onItem().transformToUniAndConcatenate(session -> {
                    var id = session.id().id().toString();
                    return MongoSessionEntity.delete(Filters.and(tenant.byId(id), Filters.eq("version", ((MongoSessionEntity.Loaded) session).version)))
                            .invoke(n -> {
                                if (n != 1) throw (RuntimeException) BookingProblem.ConcurrentModification.toException(id).get();
                            });
                })
                .collect().last().replaceWithVoid();
    }

    /**
     * Creates or updates a session. The article reference is not part of {@link Session.State},
     * hence the whole aggregate is required to create a new session.
     */
    @Override
    public Uni<SessionId> save(Entity<Session, SessionId, Session.State> entity) {
        var session = (Session) entity;
        var document = new MongoSessionEntity().set(session.id(), session.articleId(), session.state()).appointment(session.appointment());
        document.tenantId = tenant.id();
        Uni<Long> read = session instanceof MongoSessionEntity.Loaded loaded
                ? Uni.createFrom().item(loaded.version)
                : MongoSessionEntity.<MongoSessionEntity>find(tenant.byId(document.id)).firstResult().map(e -> e == null ? null : e.version);
        return read
                .flatMap(version -> version == null ? insert(document) : replace(document, version))
                .invoke(version -> {
                    if (session instanceof MongoSessionEntity.Loaded loaded) loaded.version = version;
                })
                .replaceWith(session.id());
    }

    /**
     * Updates the state of an existing session.
     */
    @Override
    public Uni<SessionId> save(SessionId id, Session.State state) {
        return MongoSessionEntity.<MongoSessionEntity>find(tenant.byId(id.id().toString())).firstResult()
                .onItem().ifNull().failWith(CommonProblem.EntityNotFound.toException("Session", id.id()))
                .flatMap(e -> {
                    // the state changes; what made it an appointment stays
                    var document = new MongoSessionEntity().set(id, new ArticleId(java.util.UUID.fromString(e.articleId)), state);
                    document.tenantId = e.tenantId;
                    document.format = e.format;
                    document.people = e.people;
                    document.meetingUrl = e.meetingUrl;
                    document.heldFor = e.heldFor;
                    document.heldUntil = e.heldUntil;
                    return replace(document, e.version);
                })
                .replaceWith(id);
    }

    @Override
    public Uni<Void> remove(SessionId id) {
        return MongoSessionEntity.delete(tenant.byId(id.id().toString())).replaceWithVoid();
    }

    /** The tenants having holds whose time is over: the cleanup runs for each of them. */
    @Override
    public Uni<List<String>> tenantsWithExpiredHolds(java.time.Instant now) {
        return MongoSessionEntity.<MongoSessionEntity>mongoCollection()
                .distinct(MongoTenantScope.FIELD, expiredHolds(now), String.class).collect().asList();
    }

    private static org.bson.conversions.Bson expiredHolds(java.time.Instant now) {
        return Filters.and(Filters.lt("heldUntil", now), Filters.size("bookings", 0));
    }

    private static Uni<Long> insert(MongoSessionEntity document) {
        document.version = 0;
        return MongoSessionEntity.<MongoSessionEntity>mongoCollection().insertOne(document)
                .onFailure(MongoSessionRepositoryAdapter::duplicate).transform(f -> conflict(document))
                .replaceWith(document.version);
    }

    /** Replaces the session read at {@code version}; fails if it changed since. */
    private static Uni<Long> replace(MongoSessionEntity document, long version) {
        document.version = version + 1;
        return MongoSessionEntity.<MongoSessionEntity>mongoCollection()
                .replaceOne(Filters.and(Filters.eq(MongoTenantScope.FIELD, document.tenantId), Filters.eq("_id", document.id),
                        Filters.eq("version", version)), document)
                .map(result -> {
                    if (result.getMatchedCount() == 0) throw conflict(document);
                    return document.version;
                });
    }

    private static boolean duplicate(Throwable f) {
        return f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY;
    }

    private static RuntimeException conflict(MongoSessionEntity document) {
        return (RuntimeException) BookingProblem.ConcurrentModification.toException(document.id).get();
    }

    private static List<Session> toDomain(List<MongoSessionEntity> entities) {
        return entities.stream().map(MongoSessionEntity::toDomain).toList();
    }
}
