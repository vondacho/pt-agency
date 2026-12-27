package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.bson.conversions.Bson;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;

import io.quarkus.arc.profile.IfBuildProfile;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.repository.RewardRepository;
import ch.obya.pta.customer.domain.vo.RewardSettings;

/** Rewards in MongoDB. Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise). */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoRewardRepository implements RewardRepository {

    private static final int ATTEMPTS = 5;
    private static final Bson LATEST_FIRST = Sorts.orderBy(Sorts.descending("earnedAt"), Sorts.ascending("_id"));

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<RewardSettings> settings() {
        return MongoRewardSettingsEntity.<MongoRewardSettingsEntity>findById(tenant.id())
                .map(e -> e == null ? RewardSettings.DEFAULT : e.toDomain());
    }

    @Override
    public Uni<Void> save(RewardSettings settings) {
        return MongoRewardSettingsEntity.of(settings, tenant.id()).persistOrUpdate().replaceWithVoid();
    }

    @Override
    public Uni<Reward> findOne(UUID id) {
        return MongoRewardEntity.<MongoRewardEntity>find(tenant.byId(id.toString())).firstResult()
                .onItem().ifNotNull().transform(MongoRewardEntity::toDomain);
    }

    @Override
    public Uni<List<Reward>> all() {
        return list(Filters.empty());
    }

    @Override
    public Uni<List<Reward>> of(UUID client) {
        return list(Filters.eq("client", client.toString()));
    }

    @Override
    public Uni<Boolean> add(Reward reward) {
        return MongoRewardEntity.of(reward, tenant.id(), 1).persist().replaceWith(true)
                .onFailure(f -> f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .recoverWithItem(false);
    }

    @Override
    public Uni<Reward> change(UUID id, UnaryOperator<Reward> change) {
        return change(tenant.id(), id.toString(), change, ATTEMPTS);
    }

    /** Across businesses: e-mails to send, each in its business. */
    @Override
    public Uni<List<Untold>> untold(Instant since) {
        return MongoRewardEntity.<MongoRewardEntity>find(Filters.and(Filters.eq("mailed", false), Filters.gt("earnedAt", since))).list()
                .map(l -> l.stream().map(e -> new Untold(e.tenantId, e.toDomain())).toList());
    }

    /** Read, changed, written only if unchanged meanwhile, else read and changed again. */
    private static Uni<Reward> change(String business, String id, UnaryOperator<Reward> change, int attempts) {
        var one = Filters.and(Filters.eq(MongoTenantScope.FIELD, business), Filters.eq("_id", id));
        return MongoRewardEntity.<MongoRewardEntity>find(one).firstResult().flatMap(found -> {
            if (found == null) return Uni.createFrom().nullItem();
            var changed = change.apply(found.toDomain());
            return MongoRewardEntity.<MongoRewardEntity>mongoCollection()
                    .replaceOne(Filters.and(one, Filters.eq("version", found.version)),
                            MongoRewardEntity.of(changed, business, found.version + 1))
                    .flatMap(written -> {
                        if (written.getMatchedCount() == 1) return Uni.createFrom().item(changed);
                        if (attempts <= 1) return Uni.createFrom().failure(new IllegalStateException("reward %s changed concurrently".formatted(id)));
                        return change(business, id, change, attempts - 1);
                    });
        });
    }

    private Uni<List<Reward>> list(Bson filter) {
        return MongoRewardEntity.<MongoRewardEntity>find(tenant.filter(filter), LATEST_FIRST).list()
                .map(l -> l.stream().map(MongoRewardEntity::toDomain).toList());
    }
}
