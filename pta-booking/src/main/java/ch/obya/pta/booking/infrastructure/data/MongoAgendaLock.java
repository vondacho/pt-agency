package ch.obya.pta.booking.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.time.LocalDate;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.Document;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;

import io.quarkus.mongodb.reactive.ReactiveMongoClient;
import io.quarkus.mongodb.reactive.ReactiveMongoCollection;
import io.smallrye.mutiny.Uni;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import ch.obya.pta.booking.application.AgendaLock;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.InstructorId;

/**
 * The agenda lock in MongoDB: a document per tenant, instructor and day ({@code agenda} collection) with its version.
 * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoAgendaLock implements AgendaLock {

    private final ReactiveMongoCollection<Document> agenda;

    @Inject
    MongoTenantScope tenant;

    MongoAgendaLock(ReactiveMongoClient client, @ConfigProperty(name = "quarkus.mongodb.database") String database) {
        this.agenda = client.getDatabase(database).getCollection("agenda");
    }

    private String key(InstructorId instructor, LocalDate day) {
        return tenant.id() + ":" + instructor.id() + ":" + day;
    }

    @Override
    public Uni<Long> version(InstructorId instructor, LocalDate day) {
        return agenda.find(Filters.eq("_id", key(instructor, day))).collect().first()
                .map(d -> d == null ? 0L : d.get("version", Number.class).longValue());
    }

    @Override
    public Uni<Void> claim(InstructorId instructor, LocalDate day, long version) {
        var id = key(instructor, day);
        if (version == 0) {
            return agenda.insertOne(new Document("_id", id).append(MongoTenantScope.FIELD, tenant.id()).append("version", 1L))
                    .onFailure(MongoAgendaLock::duplicate).transform(f -> BookingProblem.SlotNotFree.toException().get())
                    .replaceWithVoid();
        }
        return agenda.updateOne(Filters.and(Filters.eq("_id", id), Filters.eq("version", version)), Updates.inc("version", 1L))
                .map(result -> {
                    if (result.getMatchedCount() == 0) throw (RuntimeException) BookingProblem.SlotNotFree.toException().get();
                    return result;
                })
                .replaceWithVoid();
    }

    private static boolean duplicate(Throwable f) {
        return f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY;
    }
}
