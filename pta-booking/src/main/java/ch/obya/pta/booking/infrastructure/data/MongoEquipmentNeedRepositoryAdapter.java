package ch.obya.pta.booking.infrastructure.data;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.repository.EquipmentNeedRepository;
import ch.obya.pta.booking.domain.vo.EquipmentNeeds;
import ch.obya.pta.booking.infrastructure.data.postgresql.EquipmentNeedsDocument;
import ch.obya.pta.common.domain.util.CommonProblem;

/** What the classes need in MongoDB, one document per class, scoped to the current tenant; with the build profile {@code mongodb} only. */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoEquipmentNeedRepositoryAdapter implements EquipmentNeedRepository {

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<List<EquipmentNeeds>> findAll() {
        return MongoEquipmentNeedEntity.<MongoEquipmentNeedEntity>find(tenant.filter(Filters.empty())).list()
                .map(l -> l.stream().map(e -> e.data.toDomain(e.id)).toList());
    }

    @Override
    public Uni<Void> save(EquipmentNeeds needs) {
        var e = new MongoEquipmentNeedEntity();
        e.id = needs.article().id().toString();
        e.tenantId = tenant.id();
        e.data = EquipmentNeedsDocument.of(needs);
        if (needs.needs().isEmpty()) return MongoEquipmentNeedEntity.delete(tenant.byId(e.id)).replaceWithVoid();
        return MongoEquipmentNeedEntity.<MongoEquipmentNeedEntity>mongoCollection()
                .replaceOne(tenant.byId(e.id), e, new ReplaceOptions().upsert(true))
                .onFailure(f -> f instanceof MongoWriteException w && w.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .transform(f -> CommonProblem.EntityNotFound.toException("Article", e.id).get())
                .replaceWithVoid();
    }

    @Override
    public Uni<List<String>> businesses() {
        return MongoEquipmentNeedEntity.<MongoEquipmentNeedEntity>mongoCollection().distinct(MongoTenantScope.FIELD, String.class).collect().asList();
    }
}
