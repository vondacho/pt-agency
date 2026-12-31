package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.repository.GiftRepository;

/** Gifts in MongoDB. Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise). */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoGiftRepository implements GiftRepository {

    private static final int ATTEMPTS = 5;
    private static final Bson LATEST_FIRST = Sorts.orderBy(Sorts.descending("createdAt"), Sorts.ascending("_id"));

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<Gift> findOne(UUID id) {
        return MongoGiftEntity.<MongoGiftEntity>find(tenant.byId(id.toString())).firstResult()
                .onItem().ifNotNull().transform(MongoGiftEntity::toDomain);
    }

    @Override
    public Uni<Gift> byToken(String tokenHash) {
        return MongoGiftEntity.<MongoGiftEntity>find(tenant.filter(Filters.eq("tokenHash", tokenHash))).firstResult()
                .onItem().ifNotNull().transform(MongoGiftEntity::toDomain);
    }

    @Override
    public Uni<List<Gift>> all() {
        return list(Filters.empty());
    }

    @Override
    public Uni<List<Gift>> givenBy(String giver) {
        return list(Filters.eq("giverId", giver));
    }

    @Override
    public Uni<List<Gift>> usedBy(UUID customer) {
        return list(Filters.eq("usedBy", customer.toString()));
    }

    @Override
    public Uni<Long> countSentSince(Instant from) {
        return MongoGiftEntity.count(tenant.filter(Filters.gte("sentAt", from)));
    }

    @Override
    public Uni<Void> add(Gift gift) {
        return MongoGiftEntity.of(gift, tenant.id(), 1).persist().replaceWithVoid();
    }

    @Override
    public Uni<Gift> change(UUID id, UnaryOperator<Gift> change) {
        return change(tenant.id(), id.toString(), change, ATTEMPTS);
    }

    @Override
    public Uni<Void> remove(UUID id) {
        return MongoGiftEntity.delete(tenant.byId(id.toString())).replaceWithVoid();
    }

    /** Across businesses: a rule of the platform's, the same for each; each one's documents are changed as its own. */
    @Override
    public Uni<Integer> forgetAddresses(Instant now) {
        var done = Filters.and(Filters.ne("address", null),
                Filters.or(Filters.in("status", Gift.Status.USED.name(), Gift.Status.CANCELLED.name()), Filters.lte("expiresAt", now)));
        return MongoGiftEntity.<MongoGiftEntity>find(done).list()
                .flatMap(found -> Multi.createFrom().iterable(found)
                        .onItem().transformToUniAndConcatenate(e -> change(e.tenantId, e.id,
                                i -> i.addressNeeded(now) ? i : i.forgetAddress(), ATTEMPTS))
                        .collect().asList().map(List::size));
    }

    @Override
    public Uni<Integer> removeUnpaid(Instant before) {
        return MongoGiftEntity.delete(Filters.and(Filters.eq("status", Gift.Status.UNPAID.name()), Filters.lt("createdAt", before)))
                .map(Long::intValue);
    }

    /** Read, changed, written only if unchanged meanwhile, else read and changed again. */
    private static Uni<Gift> change(String business, String id, UnaryOperator<Gift> change, int attempts) {
        var one = Filters.and(Filters.eq(MongoTenantScope.FIELD, business), Filters.eq("_id", id));
        return MongoGiftEntity.<MongoGiftEntity>find(one).firstResult().flatMap(found -> {
            if (found == null) return Uni.createFrom().nullItem();
            var changed = change.apply(found.toDomain());
            return MongoGiftEntity.<MongoGiftEntity>mongoCollection()
                    .replaceOne(Filters.and(one, Filters.eq("version", found.version)),
                            MongoGiftEntity.of(changed, business, found.version + 1))
                    .flatMap(written -> {
                        if (written.getMatchedCount() == 1) return Uni.createFrom().item(changed);
                        if (attempts <= 1) return Uni.createFrom().failure(new IllegalStateException("gift %s changed concurrently".formatted(id)));
                        return change(business, id, change, attempts - 1);
                    });
        });
    }

    private Uni<List<Gift>> list(Bson filter) {
        return MongoGiftEntity.<MongoGiftEntity>find(tenant.filter(filter), LATEST_FIRST).list()
                .map(l -> l.stream().map(MongoGiftEntity::toDomain).toList());
    }
}
