package ch.obya.pta.customer.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Reward;
import ch.obya.pta.customer.domain.vo.RewardSettings;

/** The current business's rewards and its settings for them. */
public interface RewardRepository {

    /** Those not set by the owner yet: {@link RewardSettings#DEFAULT}. */
    Uni<RewardSettings> settings();

    Uni<Void> save(RewardSettings settings);

    /** Null when the business has none of this id. */
    Uni<Reward> findOne(UUID id);

    /** Every reward, the latest first. */
    Uni<List<Reward>> all();

    /** Those of a client, the latest first. */
    Uni<List<Reward>> of(UUID client);

    /** False, and nothing written, when there is one of this id already. */
    Uni<Boolean> add(Reward reward);

    /**
     * Changes the reward: when it changed meanwhile, {@code change} applies again to what it became. Null when the
     * business has none of this id.
     */
    Uni<Reward> change(UUID id, UnaryOperator<Reward> change);

    /** @param business its slug */
    record Untold(String business, Reward reward) {
    }

    /** Those of every business, earned since, whose client was not told. */
    Uni<List<Untold>> untold(Instant since);
}
