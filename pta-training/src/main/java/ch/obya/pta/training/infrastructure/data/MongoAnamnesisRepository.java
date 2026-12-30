package ch.obya.pta.training.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.AnamnesisRepository;
import ch.obya.pta.training.domain.Anamnesis;

/** The anamneses in MongoDB, every query scoped to the current business; the latest version marked. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoAnamnesisRepository implements AnamnesisRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Anamnesis> current(UUID customer) {
        return MongoAnamnesisEntity.<MongoAnamnesisEntity>find(tenant.filter(Filters.and(
                        Filters.eq("customer", customer.toString()), Filters.eq("latest", true))), Sorts.descending("version")).firstResult()
                .onItem().ifNotNull().transform(MongoAnamnesisEntity::toDomain);
    }

    @Override
    public Uni<List<Anamnesis>> history(UUID customer) {
        return MongoAnamnesisEntity.<MongoAnamnesisEntity>find(tenant.filter(Filters.eq("customer", customer.toString())),
                        Sorts.descending("version")).list()
                .map(l -> l.stream().map(MongoAnamnesisEntity::toDomain).toList());
    }

    @Override
    public Uni<List<Anamnesis>> toReview() {
        return MongoAnamnesisEntity.<MongoAnamnesisEntity>find(tenant.filter(Filters.and(
                        Filters.eq("latest", true), Filters.eq("reviewedAt", null))), Sorts.ascending("submittedAt")).list()
                .map(l -> l.stream().map(MongoAnamnesisEntity::toDomain).toList());
    }

    @Override
    public Uni<Anamnesis> add(Anamnesis anamnesis) {
        var document = MongoAnamnesisEntity.of(tenant.id(), anamnesis);
        // added first: refused when the version is taken, and the one there stays the latest
        return MongoAnamnesisEntity.mongoCollection().insertOne(document)
                .onFailure(f -> f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .transform(f -> new VersionTaken(anamnesis))
                .flatMap(x -> MongoAnamnesisEntity.mongoCollection().updateMany(tenant.filter(Filters.and(
                        Filters.eq("customer", document.customer), Filters.lt("version", anamnesis.version()))), Updates.set("latest", false)))
                .flatMap(former -> anamnesis.version() == 1 || former.getMatchedCount() > 0 ? Uni.createFrom().item(anamnesis)
                        // a next version of none: erased meanwhile, nothing of it comes back
                        : MongoAnamnesisEntity.mongoCollection().deleteOne(tenant.byId(document.id)).flatMap(n -> Uni.createFrom().failure(new VersionTaken(anamnesis))));
    }

    @Override
    public Uni<Long> eraseSentBefore(UUID customer, Instant before) {
        return MongoAnamnesisEntity.delete(tenant.filter(Filters.and(Filters.eq("customer", customer.toString()), Filters.lt("submittedAt", before))));
    }

    @Override
    public Uni<Long> erase(UUID customer) {
        return MongoAnamnesisEntity.delete(tenant.filter(Filters.eq("customer", customer.toString())));
    }
}
