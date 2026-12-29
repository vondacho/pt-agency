package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.time.Instant;
import java.util.List;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.booking.domain.repository.InstructorRepository;
import ch.obya.pta.booking.domain.repository.VenueRepository;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Venue;
import ch.obya.pta.booking.domain.vo.VenueId;
import ch.obya.pta.booking.infrastructure.data.SeedWriter;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/**
 * Instructors and venues of the current business in PostgreSQL (JSONB documents,
 * pta-storage); also the seeds' writer. The MongoDB adapters replace it with the build profile {@code mongodb}.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgRegistry implements InstructorRepository, VenueRepository, SeedWriter {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    @Inject
    PgSessionRepository sessionRepository;

    private Documents<InstructorDocument> instructors;
    private Documents<VenueDocument> venues;

    @PostConstruct
    void init() {
        instructors = new Documents<>(pool, json, "booking", "instructor", InstructorDocument.class);
        venues = new Documents<>(pool, json, "booking", "venue", VenueDocument.class);
    }

    @Override
    public Uni<Instructor> findOne(InstructorId id) {
        return instructors.find(business(), id.id().toString()).onItem().ifNotNull().transform(InstructorDocument::toDomain);
    }

    @Override
    public Uni<List<Instructor>> findAll() {
        return members().map(l -> l.stream().map(Member::instructor).toList());
    }

    @Override
    public Uni<List<Instructor>> findEveryone() {
        return instructors.list(business(), Where.all(), "data->>'name'")
                .map(l -> l.stream().map(InstructorDocument::toDomain).toList());
    }

    @Override
    public Uni<List<Member>> members() {
        return instructors.list(business(), Where.all(), "data->>'name'")
                .map(l -> l.stream().map(d -> new Member(d.toDomain(), d.account)).filter(m -> !m.instructor().left()).toList());
    }

    @Override
    public Uni<Instructor> findFormer(String account) {
        return instructors.list(business(), Where.of("data->>'formerAccount' = ?", account), null)
                .map(l -> l.stream().map(InstructorDocument::toDomain).filter(Instructor::left).findFirst().orElse(null));
    }

    @Override
    public Uni<Boolean> leave(InstructorId id) {
        return instructors.update(business(), id.id().toString(), d -> {
            if (d.account != null) d.formerAccount = d.account;
            d.account = null;
            d.left = true;
            return d;
        }).map(java.util.Objects::nonNull);
    }

    @Override
    public Uni<Instructor> findByAccount(String account) {
        return instructors.list(business(), Where.of("data->>'account' = ?", account), null)
                .map(l -> l.isEmpty() ? null : l.get(0).toDomain());
    }

    @Override
    public Uni<List<Engagement>> engagementsOf(String account) {
        // across businesses: the platform's own query (no tenant)
        return instructors.acrossBusinesses(Where.of("data->>'account' = ?", account), "tenant_id")
                .map(l -> l.stream().map(o -> new Engagement(o.tenant(), o.document().data().toDomain())).toList());
    }

    @Override
    public Uni<List<Venue>> findAllVenues() {
        return venues.list(business(), Where.all(), "data->>'name'").map(l -> l.stream().map(VenueDocument::toDomain).toList());
    }

    @Override
    public Uni<Venue> findOne(VenueId id) {
        return venues.find(business(), id.id().toString()).onItem().ifNotNull().transform(VenueDocument::toDomain);
    }

    @Override
    public Uni<Void> save(Instructor instructor, String account) {
        var d = new InstructorDocument();
        d.id = instructor.id().id().toString();
        d.name = instructor.name();
        d.bio = instructor.bio();
        d.account = account;
        return instructors.put(business(), d.id, d);
    }

    @Override
    public Uni<Boolean> remove(InstructorId id) {
        return instructors.delete(business(), id.id().toString());
    }

    @Override
    public Uni<Void> save(Venue venue) {
        var d = new VenueDocument();
        d.id = venue.id().id().toString();
        d.name = venue.name();
        d.address = venue.address();
        d.accessNotes = venue.accessNotes();
        d.mapUrl = venue.mapUrl();
        d.position = VenueDocument.PositionDocument.of(venue.position());
        d.country = venue.country();
        return venues.put(business(), d.id, d);
    }

    @Override
    public Uni<Boolean> remove(VenueId id) {
        return venues.delete(business(), id.id().toString());
    }

    @Override
    public Uni<Void> registry(List<InstructorDocument> instructors, List<VenueDocument> venues) {
        return Multi.createFrom().iterable(instructors).onItem().transformToUniAndConcatenate(i -> this.instructors.put(i.tenantId, i.id, i))
                .collect().last()
                .flatMap(x -> Multi.createFrom().iterable(venues).onItem().transformToUniAndConcatenate(v -> this.venues.put(v.tenantId, v.id, v))
                        .collect().last())
                .replaceWithVoid();
    }

    @Override
    public Uni<Void> sessions(List<SessionDocument> sessions) {
        return Multi.createFrom().iterable(sessions)
                .onItem().transformToUniAndConcatenate(s -> sessionRepository.documents().put(s.tenantId, s.id, s))
                .collect().last().replaceWithVoid();
    }

    @Override
    public Uni<Void> holdUntil(String tenant, String session, Instant until) {
        return sessionRepository.documents().update(tenant, session, d -> {
            d.heldUntil = until;
            return d;
        }).replaceWithVoid();
    }

    private String business() {
        return tenant.current().value();
    }
}
