package ch.obya.pta.booking.infrastructure.data;

import java.time.Instant;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.model.Filters;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.infrastructure.data.postgresql.InstructorDocument;
import ch.obya.pta.booking.infrastructure.data.postgresql.SessionDocument;
import ch.obya.pta.booking.infrastructure.data.postgresql.VenueDocument;

/** The seeds in MongoDB: each document replaces the one of its id. Kept for later: build profile {@code mongodb} only. */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoSeedWriter implements SeedWriter {

    @Inject
    ObjectMapper json;

    @Override
    public Uni<Void> registry(List<InstructorDocument> instructors, List<VenueDocument> venues) {
        var i = instructors.stream().map(d -> {
            var e = json.convertValue(d, MongoInstructorEntity.class);
            e.tenantId = d.tenantId;
            return e;
        }).toList();
        var v = venues.stream().map(d -> {
            var e = json.convertValue(d, MongoVenueEntity.class);
            e.tenantId = d.tenantId;
            return e;
        }).toList();
        return MongoInstructorEntity.delete(Filters.in("_id", i.stream().map(e -> e.id).toList()))
                .flatMap(n -> MongoInstructorEntity.persist(i))
                .flatMap(n -> MongoVenueEntity.delete(Filters.in("_id", v.stream().map(e -> e.id).toList())))
                .flatMap(n -> MongoVenueEntity.persist(v));
    }

    @Override
    public Uni<Void> sessions(List<SessionDocument> sessions) {
        var s = sessions.stream().map(d -> {
            var e = json.convertValue(d, MongoSessionEntity.class);
            e.tenantId = d.tenantId;
            return e;
        }).toList();
        return MongoSessionEntity.delete(Filters.in("_id", s.stream().map(e -> e.id).toList()))
                .flatMap(n -> MongoSessionEntity.persist(s));
    }

    @Override
    public Uni<Void> holdUntil(String tenant, String session, Instant until) {
        return MongoSessionEntity.update("heldUntil", until).where("_id = ?1 and tenantId = ?2", session, tenant).replaceWithVoid();
    }
}
