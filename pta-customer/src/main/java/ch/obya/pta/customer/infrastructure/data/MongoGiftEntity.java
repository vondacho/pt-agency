package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;

/** A gift, its ids as strings; {@code version} is raised by each write. */
@MongoEntity(collection = "gift")
public class MongoGiftEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public long version;
    public Inviter.Kind giverKind;
    public String giverId;
    public String giverName;
    public String article;
    public String articleName;
    public String duration;
    public Integer sessions;
    public String usedBy;
    public String tokenHash;
    public String address;
    public String language;
    public String message;
    public Instant createdAt;
    public Instant sentAt;
    public Instant expiresAt;
    public Gift.Status status;
    public int sends;
    public boolean mailed;
    public Instant sendingSince;
    public String payment;
    public Instant usedAt;
    public boolean given;
    public Integer reward;
    public Boolean newClient;

    static MongoGiftEntity of(Gift g, String tenant, long version) {
        var e = new MongoGiftEntity();
        e.id = g.id().toString();
        e.tenantId = tenant;
        e.version = version;
        e.giverKind = g.giver().kind();
        e.giverId = g.giver().id();
        e.giverName = g.giver().name();
        e.article = g.item().article().toString();
        e.articleName = g.item().name();
        e.duration = g.item().duration();
        e.sessions = g.item().sessions();
        e.usedBy = g.usedBy() == null ? null : g.usedBy().toString();
        e.tokenHash = g.tokenHash();
        e.address = g.address();
        e.language = g.language();
        e.message = g.message();
        e.createdAt = g.createdAt();
        e.sentAt = g.sentAt();
        e.expiresAt = g.expiresAt();
        e.status = g.status();
        e.sends = g.sends();
        e.mailed = g.mailed();
        e.sendingSince = g.sendingSince();
        e.payment = g.payment();
        e.usedAt = g.usedAt();
        e.given = g.given();
        e.reward = g.reward();
        e.newClient = g.newClient();
        return e;
    }

    Gift toDomain() {
        return new Gift(UUID.fromString(id), tokenHash, address, new Inviter(giverKind, giverId, giverName), language, message,
                new Gift.Item(UUID.fromString(article), articleName, duration, sessions), createdAt, sentAt, expiresAt, status,
                sends, mailed, sendingSince, payment, usedBy == null ? null : UUID.fromString(usedBy), usedAt, given,
                reward, newClient);
    }
}
