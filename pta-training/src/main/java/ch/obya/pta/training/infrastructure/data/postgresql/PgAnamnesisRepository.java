package ch.obya.pta.training.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.storage.Where;
import io.vertx.mutiny.sqlclient.Tuple;
import io.vertx.pgclient.PgException;

import ch.obya.pta.training.application.AnamnesisRepository;
import ch.obya.pta.training.domain.Anamnesis;

/**
 * The customers' anamneses in PostgreSQL (health data: only the business's own), every version kept, the latest
 * marked; a new version and that mark change in one transaction.
 */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgAnamnesisRepository implements AnamnesisRepository {

    @Inject
    TrainingTables tables;

    private static Where of(UUID customer) {
        return Where.of("data->>'customer' = ?", customer.toString());
    }

    private static final String UNIQUE_VIOLATION = "23505";

    private static final Where LATEST = Where.of("(data->>'latest')::boolean");

    @Override
    public Uni<Anamnesis> current(UUID customer) {
        return tables.anamneses().list(tables.business(), of(customer).and(LATEST), null)
                .map(l -> l.isEmpty() ? null : l.get(0).toDomain());
    }

    @Override
    public Uni<List<Anamnesis>> history(UUID customer) {
        return tables.anamneses().list(tables.business(), of(customer), "(data->>'version')::int desc")
                .map(l -> l.stream().map(AnamnesisDocument::toDomain).toList());
    }

    @Override
    public Uni<List<Anamnesis>> toReview() {
        return tables.anamneses().list(tables.business(), LATEST.and(Where.of("data->>'reviewedAt' is null")),
                        "(data->>'submittedAt')::timestamptz")
                .map(l -> l.stream().map(AnamnesisDocument::toDomain).toList());
    }

    @Override
    public Uni<Anamnesis> add(Anamnesis anamnesis) {
        var business = tables.business();
        var d = AnamnesisDocument.of(business, anamnesis);
        String data;
        try {
            data = tables.json().writeValueAsString(d);
        } catch (tools.jackson.core.JacksonException e) {
            return Uni.createFrom().failure(new IllegalStateException(e));
        }
        return tables.pool().withTransaction(tx -> tx.preparedQuery("""
                                update training.anamnesis set data = jsonb_set(data, '{latest}', 'false'), version = version + 1, updated_at = now()
                                where tenant_id = $1 and data->>'customer' = $2 and (data->>'latest')::boolean""")
                        .execute(Tuple.of(business, d.customer))
                        // a next version of none: erased meanwhile, nothing of it comes back
                        .invoke(former -> {
                            if (anamnesis.version() > 1 && former.rowCount() == 0) throw new VersionTaken(anamnesis);
                        })
                        .flatMap(x -> tx.preparedQuery("""
                                        insert into training.anamnesis (id, tenant_id, version, data, updated_at)
                                        values ($1, $2, 1, $3::text::jsonb, now())""")
                                .execute(Tuple.of(d.id, business, data))))
                .onFailure(f -> f instanceof PgException e && UNIQUE_VIOLATION.equals(e.getSqlState())).transform(f -> new VersionTaken(anamnesis))
                .replaceWith(anamnesis);
    }

    @Override
    public Uni<Long> eraseSentBefore(UUID customer, Instant before) {
        return tables.anamneses().deleteWhere(tables.business(),
                of(customer).and(Where.of("(data->>'submittedAt')::timestamptz < ?", OffsetDateTime.ofInstant(before, ZoneOffset.UTC))));
    }

    @Override
    public Uni<Long> erase(UUID customer) {
        return tables.anamneses().deleteWhere(tables.business(), of(customer));
    }
}
