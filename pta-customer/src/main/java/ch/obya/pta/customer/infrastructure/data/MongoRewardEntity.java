package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.customer.domain.aggregate.Reward;

/** A reward, its ids as strings; {@code version} is raised by each write. */
@MongoEntity(collection = "reward")
public class MongoRewardEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public long version;
    public Reward.Source source;
    public String client;
    public String friend;
    public Reward.Kind kind;
    public String article;
    public String articleName;
    public int amount;
    public List<String> sessions = new ArrayList<>();
    public Instant earnedAt;
    public Reward.Status status;
    public LocalDate validFrom;
    public LocalDate validTo;
    public boolean mailed;
    public Instant triedAt;

    static MongoRewardEntity of(Reward r, String tenant, long version) {
        var e = new MongoRewardEntity();
        e.id = r.id().toString();
        e.tenantId = tenant;
        e.version = version;
        e.source = r.source();
        e.client = r.client().toString();
        e.friend = r.friend().toString();
        e.kind = r.kind();
        e.article = r.article() == null ? null : r.article().toString();
        e.articleName = r.articleName();
        e.amount = r.amount();
        e.sessions = r.sessions().stream().map(UUID::toString).toList();
        e.earnedAt = r.earnedAt();
        e.status = r.status();
        e.validFrom = r.from();
        e.validTo = r.to();
        e.mailed = r.mailed();
        e.triedAt = r.triedAt();
        return e;
    }

    Reward toDomain() {
        return new Reward(UUID.fromString(id), source, UUID.fromString(client), UUID.fromString(friend), kind,
                article == null ? null : UUID.fromString(article), articleName, amount, sessions.stream().map(UUID::fromString).toList(),
                earnedAt, status, validFrom, validTo, mailed, triedAt);
    }
}
