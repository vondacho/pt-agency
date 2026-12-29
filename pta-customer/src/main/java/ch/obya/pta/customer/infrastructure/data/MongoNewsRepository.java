package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;
import tools.jackson.databind.ObjectMapper;

import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.repository.NewsRepository;

/** News in MongoDB. Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise). */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoNewsRepository implements NewsRepository {

    private static final int ATTEMPTS = 5;

    @Inject
    MongoTenantScope tenant;

    @Inject
    ObjectMapper json;

    @Override
    public Uni<News> findOne(UUID id) {
        return MongoNewsEntity.<MongoNewsEntity>find(tenant.byId(id.toString())).firstResult().onItem().ifNotNull().transform(this::read);
    }

    @Override
    public Uni<Boolean> add(News news) {
        return entity(news, tenant.id(), 1).persist().replaceWith(true)
                .onFailure(f -> f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .recoverWithItem(false);
    }

    @Override
    public Uni<News> change(UUID id, UnaryOperator<News> change) {
        return change(tenant.id(), id.toString(), change, ATTEMPTS);
    }

    @Override
    public Uni<List<Untold>> untold() {
        return MongoNewsEntity.<MongoNewsEntity>find(Filters.eq("open", true), Sorts.ascending("receivedAt", "_id")).list()
                .map(l -> l.stream().map(e -> new Untold(e.tenantId, read(e))).toList());
    }

    @Override
    public Uni<Long> forget(Instant before) {
        return MongoNewsEntity.delete(Filters.and(Filters.eq("open", false), Filters.lt("receivedAt", before)));
    }

    /** Read, changed, written only if unchanged meanwhile, else read and changed again. */
    private Uni<News> change(String business, String id, UnaryOperator<News> change, int attempts) {
        var one = Filters.and(Filters.eq(MongoTenantScope.FIELD, business), Filters.eq("_id", id));
        return MongoNewsEntity.<MongoNewsEntity>find(one).firstResult().flatMap(found -> {
            if (found == null) return Uni.createFrom().nullItem();
            var changed = change.apply(read(found));
            return MongoNewsEntity.<MongoNewsEntity>mongoCollection()
                    .replaceOne(Filters.and(one, Filters.eq("version", found.version)), entity(changed, business, found.version + 1))
                    .flatMap(written -> {
                        if (written.getMatchedCount() == 1) return Uni.createFrom().item(changed);
                        if (attempts <= 1) return Uni.createFrom().failure(new IllegalStateException("news %s changed concurrently".formatted(id)));
                        return change(business, id, change, attempts - 1);
                    });
        });
    }

    private News read(MongoNewsEntity e) {
        return json.readValue(e.json, News.class);
    }

    private MongoNewsEntity entity(News n, String business, long version) {
        var e = new MongoNewsEntity();
        e.id = n.id().toString();
        e.tenantId = business;
        e.version = version;
        e.open = n.open();
        e.receivedAt = n.receivedAt();
        e.json = json.writeValueAsString(n);
        return e;
    }
}
