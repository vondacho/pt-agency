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
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.vo.InvitationSettings;

/** Invitations in MongoDB. Kept for later: active with the build profile {@code mongodb} only (PostgreSQL otherwise). */
@ApplicationScoped
@IfBuildProfile("mongodb")
public class MongoInvitationRepository implements InvitationRepository {

    private static final int ATTEMPTS = 5;
    private static final Bson LATEST_FIRST = Sorts.orderBy(Sorts.descending("sentAt"), Sorts.ascending("_id"));

    @Inject
    MongoTenantScope tenant;

    @Override
    public Uni<InvitationSettings> settings() {
        return MongoInvitationSettingsEntity.<MongoInvitationSettingsEntity>findById(tenant.id())
                .map(e -> e == null ? InvitationSettings.DEFAULT : e.toDomain());
    }

    @Override
    public Uni<Void> save(InvitationSettings settings) {
        return MongoInvitationSettingsEntity.of(settings, tenant.id()).persistOrUpdate().replaceWithVoid();
    }

    @Override
    public Uni<Invitation> byToken(String tokenHash) {
        return MongoInvitationEntity.<MongoInvitationEntity>find(tenant.filter(Filters.eq("tokenHash", tokenHash))).firstResult()
                .onItem().ifNotNull().transform(MongoInvitationEntity::toDomain);
    }

    @Override
    public Uni<List<Invitation>> all() {
        return list(Filters.empty());
    }

    @Override
    public Uni<List<Invitation>> sentBy(String inviter) {
        return list(Filters.eq("inviterId", inviter));
    }

    @Override
    public Uni<List<Invitation>> sentTo(String addressKey) {
        return list(Filters.eq("addressKey", addressKey));
    }

    @Override
    public Uni<List<Invitation>> usedBy(UUID customer) {
        return list(Filters.eq("usedBy", customer.toString()));
    }

    @Override
    public Uni<Long> countSince(Instant from) {
        return MongoInvitationEntity.count(tenant.filter(Filters.gte("sentAt", from)));
    }

    @Override
    public Uni<Boolean> add(Invitation invitation) {
        return MongoInvitationEntity.of(invitation, tenant.id(), 1).persist().replaceWith(true)
                .onFailure(f -> f instanceof MongoWriteException e && e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY)
                .recoverWithItem(false);
    }

    @Override
    public Uni<Invitation> change(UUID id, UnaryOperator<Invitation> change) {
        return change(tenant.id(), id.toString(), change, ATTEMPTS);
    }

    @Override
    public Uni<Void> remove(UUID id) {
        return MongoInvitationEntity.delete(tenant.byId(id.toString())).replaceWithVoid();
    }

    /** Across businesses: a rule of the platform's, the same for each; each one's documents are changed as its own. */
    @Override
    public Uni<Integer> forgetAddresses(Instant now) {
        var done = Filters.and(Filters.ne("address", null),
                Filters.or(Filters.ne("status", Invitation.Status.SENT.name()), Filters.lte("expiresAt", now)));
        return MongoInvitationEntity.<MongoInvitationEntity>find(done).list()
                .flatMap(found -> Multi.createFrom().iterable(found)
                        .onItem().transformToUniAndConcatenate(e -> change(e.tenantId, e.id,
                                i -> i.addressNeeded(now) ? i : i.forgetAddress(), ATTEMPTS))
                        .collect().asList().map(List::size));
    }

    /** Read, changed, written only if unchanged meanwhile, else read and changed again. */
    private static Uni<Invitation> change(String business, String id, UnaryOperator<Invitation> change, int attempts) {
        var one = Filters.and(Filters.eq(MongoTenantScope.FIELD, business), Filters.eq("_id", id));
        return MongoInvitationEntity.<MongoInvitationEntity>find(one).firstResult().flatMap(found -> {
            if (found == null) return Uni.createFrom().nullItem();
            var changed = change.apply(found.toDomain());
            return MongoInvitationEntity.<MongoInvitationEntity>mongoCollection()
                    .replaceOne(Filters.and(one, Filters.eq("version", found.version)),
                            MongoInvitationEntity.of(changed, business, found.version + 1))
                    .flatMap(written -> {
                        if (written.getMatchedCount() == 1) return Uni.createFrom().item(changed);
                        if (attempts <= 1) return Uni.createFrom().failure(new IllegalStateException("invitation %s changed concurrently".formatted(id)));
                        return change(business, id, change, attempts - 1);
                    });
        });
    }

    private Uni<List<Invitation>> list(Bson filter) {
        return MongoInvitationEntity.<MongoInvitationEntity>find(tenant.filter(filter), LATEST_FIRST).list()
                .map(l -> l.stream().map(MongoInvitationEntity::toDomain).toList());
    }
}
