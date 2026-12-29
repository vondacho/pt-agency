package ch.obya.pta.customer.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import tools.jackson.databind.ObjectMapper;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.repository.NewsRepository;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/** News of the sessions in PostgreSQL: one row each. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgNewsRepository implements NewsRepository {

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<News> news;

    @PostConstruct
    void init() {
        news = new Documents<>(pool, json, "customer", "news", News.class);
    }

    @Override
    public Uni<News> findOne(UUID id) {
        return news.find(business(), id.toString());
    }

    @Override
    public Uni<Boolean> add(News heard) {
        return news.putIfVersion(business(), heard.id().toString(), heard, 0);
    }

    @Override
    public Uni<News> change(UUID id, UnaryOperator<News> change) {
        return news.update(business(), id.toString(), change);
    }

    /** Across businesses: e-mails to send, each in its business; in the order they were heard of. */
    @Override
    public Uni<List<Untold>> untold() {
        return news.acrossBusinesses(Where.of("data->>'open' = 'true'"), "(data->>'receivedAt')::timestamptz, id")
                .map(l -> l.stream().map(o -> new Untold(o.tenant(), o.document().data())).toList());
    }

    @Override
    public Uni<Long> forget(Instant before) {
        var old = Where.of("data->>'open' = 'false' and (data->>'receivedAt')::timestamptz < ?", before.atOffset(ZoneOffset.UTC));
        return news.tenantsWhere(old).flatMap(businesses -> Multi.createFrom().iterable(businesses)
                .onItem().transformToUniAndConcatenate(b -> news.deleteWhere(b, old))
                .collect().asList().map(l -> l.stream().mapToLong(Long::longValue).sum()));
    }

    private String business() {
        return tenant.current().value();
    }
}
