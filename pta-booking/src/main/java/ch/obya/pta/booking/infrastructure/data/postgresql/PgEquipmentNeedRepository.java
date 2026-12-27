package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.List;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.booking.domain.repository.EquipmentNeedRepository;
import ch.obya.pta.booking.domain.vo.EquipmentNeeds;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/** What the current business's classes need, in PostgreSQL: a row per class needing some, a JSONB document (pta-storage). */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgEquipmentNeedRepository implements EquipmentNeedRepository {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<EquipmentNeedsDocument> needs;

    @PostConstruct
    void init() {
        needs = new Documents<>(pool, json, "booking", "equipment_need", EquipmentNeedsDocument.class);
    }

    @Override
    public Uni<List<EquipmentNeeds>> findAll() {
        return needs.listVersioned(tenant.current().value(), Where.all(), "id")
                .map(l -> l.stream().map(v -> v.data().toDomain(v.id())).toList());
    }

    /** Another business's class is never replaced, but unknown here. */
    @Override
    public Uni<Void> save(EquipmentNeeds given) {
        var id = given.article().id().toString();
        if (given.needs().isEmpty()) return needs.delete(tenant.current().value(), id).replaceWithVoid();
        return needs.put(tenant.current().value(), id, EquipmentNeedsDocument.of(given))
                .onFailure(Documents.IdTakenException.class)
                .transform(f -> CommonProblem.EntityNotFound.toException("Article", id).get())
                .replaceWithVoid();
    }

    @Override
    public Uni<List<String>> businesses() {
        return needs.tenantsWhere(Where.all());
    }
}
