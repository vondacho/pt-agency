package ch.obya.pta.customer.infrastructure.data;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.customer.domain.vo.InvitationSettings;

/** A business's settings for invitations, under its slug. */
@MongoEntity(collection = "invitationSettings")
public class MongoInvitationSettingsEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public List<String> sessions = new ArrayList<>();
    public boolean clientsMayInvite;
    public int perClientPerYear;
    public Integer perCoachPerYear;
    public Integer perStaffPerYear;

    static MongoInvitationSettingsEntity of(InvitationSettings s, String tenant) {
        var e = new MongoInvitationSettingsEntity();
        e.id = tenant;
        e.sessions = s.sessions().stream().map(UUID::toString).toList();
        e.clientsMayInvite = s.clientsMayInvite();
        e.perClientPerYear = s.perClientPerYear();
        e.perCoachPerYear = s.perCoachPerYear();
        e.perStaffPerYear = s.perStaffPerYear();
        return e;
    }

    InvitationSettings toDomain() {
        return new InvitationSettings(sessions.stream().map(UUID::fromString).toList(), clientsMayInvite, perClientPerYear,
                perCoachPerYear, perStaffPerYear);
    }
}
