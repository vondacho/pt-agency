package ch.obya.pta.customer.infrastructure.data;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.customer.domain.aggregate.Invitation;

/** An invitation, its ids as strings; {@code version} is raised by each write. */
@MongoEntity(collection = "invitation")
public class MongoInvitationEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public long version;
    public String tokenHash;
    public String addressKey;
    public String address;
    public Invitation.Inviter.Kind inviterKind;
    public String inviterId;
    public String inviterName;
    public String language;
    public List<String> sessions = new ArrayList<>();
    public Instant sentAt;
    public Instant expiresAt;
    public Invitation.Status status;
    public String usedBy;
    public Instant usedAt;
    public String session;
    public boolean passGiven;

    static MongoInvitationEntity of(Invitation i, String tenant, long version) {
        var e = new MongoInvitationEntity();
        e.id = i.id().toString();
        e.tenantId = tenant;
        e.version = version;
        e.tokenHash = i.tokenHash();
        e.addressKey = i.addressKey();
        e.address = i.address();
        e.inviterKind = i.inviter().kind();
        e.inviterId = i.inviter().id();
        e.inviterName = i.inviter().name();
        e.language = i.language();
        e.sessions = i.sessions().stream().map(UUID::toString).toList();
        e.sentAt = i.sentAt();
        e.expiresAt = i.expiresAt();
        e.status = i.status();
        e.usedBy = i.usedBy() == null ? null : i.usedBy().toString();
        e.usedAt = i.usedAt();
        e.session = i.session() == null ? null : i.session().toString();
        e.passGiven = i.passGiven();
        return e;
    }

    Invitation toDomain() {
        return new Invitation(UUID.fromString(id), tokenHash, addressKey, address,
                new Invitation.Inviter(inviterKind, inviterId, inviterName), language,
                sessions.stream().map(UUID::fromString).toList(), sentAt, expiresAt, status,
                usedBy == null ? null : UUID.fromString(usedBy), usedAt, session == null ? null : UUID.fromString(session), passGiven);
    }
}
