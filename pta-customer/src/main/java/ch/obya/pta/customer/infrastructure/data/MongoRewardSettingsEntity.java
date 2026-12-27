package ch.obya.pta.customer.infrastructure.data;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.customer.domain.vo.RewardSettings;

/** A business's settings for rewards, under its slug. */
@MongoEntity(collection = "rewardSettings")
public class MongoRewardSettingsEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public boolean forInvitations;
    public Map<String, Integer> forGifts = new HashMap<>();

    static MongoRewardSettingsEntity of(RewardSettings s, String tenant) {
        var e = new MongoRewardSettingsEntity();
        e.id = tenant;
        e.forInvitations = s.forInvitations();
        e.forGifts = s.forGifts().entrySet().stream().collect(Collectors.toMap(a -> a.getKey().toString(), Map.Entry::getValue));
        return e;
    }

    RewardSettings toDomain() {
        return new RewardSettings(forInvitations, forGifts.entrySet().stream()
                .collect(Collectors.toMap(a -> UUID.fromString(a.getKey()), Map.Entry::getValue)));
    }
}
