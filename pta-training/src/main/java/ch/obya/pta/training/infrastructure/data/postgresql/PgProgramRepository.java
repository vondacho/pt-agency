package ch.obya.pta.training.infrastructure.data.postgresql;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Where;
import ch.obya.pta.training.application.ProgramRepository;
import ch.obya.pta.training.domain.Program;

/** The business's programmes (a customer's, or templates) in PostgreSQL, latest changed first. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgProgramRepository implements ProgramRepository {

    @Inject
    TrainingTables tables;

    @Override
    public Uni<List<Program>> find(UUID customer, boolean templates, Program.Status status) {
        var where = Where.all();
        if (customer != null) where = where.and(Where.of("data->>'customer' = ?", customer.toString()));
        else if (templates) where = where.and(Where.of("data->>'customer' is null"));
        if (status != null) where = where.and(Where.of("data->>'status' = ?", status.name()));
        return tables.programs().list(tables.business(), where, "(data->>'updatedAt')::timestamptz desc")
                .map(l -> l.stream().map(ProgramDocument::toDomain).toList());
    }

    @Override
    public Uni<Program> findOne(UUID id) {
        return tables.programs().find(tables.business(), id.toString()).onItem().ifNotNull().transform(ProgramDocument::toDomain);
    }

    @Override
    public Uni<Program> save(Program program) {
        var d = ProgramDocument.of(tables.business(), program);
        return tables.programs().put(tables.business(), d.id, d).replaceWith(program);
    }

    @Override
    public Uni<Boolean> remove(UUID id) {
        return tables.programs().delete(tables.business(), id.toString());
    }

    @Override
    public Uni<Long> eraseOf(UUID customer) {
        return tables.programs().deleteWhere(tables.business(), Where.of("data->>'customer' = ?", customer.toString()));
    }
}
