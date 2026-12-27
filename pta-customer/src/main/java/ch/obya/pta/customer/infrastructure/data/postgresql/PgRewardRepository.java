package ch.obya.pta.customer.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.repository.RewardRepository;
import ch.obya.pta.customer.domain.vo.RewardSettings;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/** Rewards in PostgreSQL: one row each; the business's settings, one row under its slug. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgRewardRepository implements RewardRepository {

    private static final String LATEST_FIRST = "(data->>'earnedAt')::timestamptz desc, id";

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<Reward> rewards;
    private Documents<RewardSettings> settings;

    @PostConstruct
    void init() {
        rewards = new Documents<>(pool, json, "customer", "reward", Reward.class);
        settings = new Documents<>(pool, json, "customer", "reward_settings", RewardSettings.class);
    }

    @Override
    public Uni<RewardSettings> settings() {
        return settings.find(business(), business()).onItem().ifNull().continueWith(RewardSettings.DEFAULT);
    }

    @Override
    public Uni<Void> save(RewardSettings changed) {
        return settings.put(business(), business(), changed);
    }

    @Override
    public Uni<Reward> findOne(UUID id) {
        return rewards.find(business(), id.toString());
    }

    @Override
    public Uni<List<Reward>> all() {
        return rewards.list(business(), Where.all(), LATEST_FIRST);
    }

    @Override
    public Uni<List<Reward>> of(UUID client) {
        return rewards.list(business(), Where.of("data->>'client' = ?", client.toString()), LATEST_FIRST);
    }

    @Override
    public Uni<Boolean> add(Reward reward) {
        return rewards.putIfVersion(business(), reward.id().toString(), reward, 0);
    }

    @Override
    public Uni<Reward> change(UUID id, UnaryOperator<Reward> change) {
        return rewards.update(business(), id.toString(), change);
    }

    /** Across businesses: e-mails to send, each in its business. */
    @Override
    public Uni<List<Untold>> untold(Instant since) {
        return rewards.acrossBusinesses(Where.of("data->>'mailed' = 'false' and (data->>'earnedAt')::timestamptz > ?", since.atOffset(ZoneOffset.UTC)), "id")
                .map(l -> l.stream().map(o -> new Untold(o.tenant(), o.document().data())).toList());
    }

    private String business() {
        return tenant.current().value();
    }
}
