package ch.obya.pta.training.infrastructure.data;

import io.quarkus.arc.profile.IfBuildProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.application.ProgramRepository;
import ch.obya.pta.training.domain.Program;

/** The programmes in MongoDB, every query scoped to the current business. * Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise).
 */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoProgramRepository implements ProgramRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<Program>> find(UUID customer, boolean templates, Program.Status status) {
        var filters = new ArrayList<Bson>();
        if (customer != null) filters.add(Filters.eq("customer", customer.toString()));
        else if (templates) filters.add(Filters.eq("customer", null));
        if (status != null) filters.add(Filters.eq("status", status.name()));
        return MongoProgramEntity.<MongoProgramEntity>find(tenant.filter(filters.isEmpty() ? Filters.empty() : Filters.and(filters)),
                        Sorts.descending("updatedAt")).list()
                .map(l -> l.stream().map(MongoProgramEntity::toDomain).toList());
    }

    @Override
    public Uni<Program> findOne(UUID id) {
        return MongoProgramEntity.<MongoProgramEntity>find(tenant.byId(id.toString())).firstResult()
                .onItem().ifNotNull().transform(MongoProgramEntity::toDomain);
    }

    @Override
    public Uni<Program> save(Program program) {
        var document = MongoProgramEntity.of(tenant.id(), program);
        return MongoProgramEntity.mongoCollection().replaceOne(tenant.byId(document.id), document, new ReplaceOptions().upsert(true))
                .replaceWith(program);
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        return MongoProgramEntity.delete(tenant.byId(id.toString())).map(n -> n > 0);
    }

    @Override
    public Uni<Long> eraseOf(UUID customer) {
        return MongoProgramEntity.delete(tenant.filter(Filters.eq("customer", customer.toString())));
    }
}
