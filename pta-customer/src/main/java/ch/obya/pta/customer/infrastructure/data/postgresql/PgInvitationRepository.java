package ch.obya.pta.customer.infrastructure.data.postgresql;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.databind.ObjectMapper;

import io.quarkus.arc.profile.UnlessBuildProfile;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import io.vertx.mutiny.sqlclient.Pool;
import io.vertx.pgclient.PgException;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.vo.InvitationSettings;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/** Invitations in PostgreSQL: one row each; the business's settings, one row under its slug. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgInvitationRepository implements InvitationRepository {

    private static final String LATEST_FIRST = "(data->>'sentAt')::timestamptz desc, id";
    private static final String UNIQUE_VIOLATION = "23505";

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<Invitation> invitations;
    private Documents<InvitationSettings> settings;

    @PostConstruct
    void init() {
        invitations = new Documents<>(pool, json, "customer", "invitation", Invitation.class);
        settings = new Documents<>(pool, json, "customer", "invitation_settings", InvitationSettings.class);
    }

    @Override
    public Uni<InvitationSettings> settings() {
        return settings.find(business(), business()).onItem().ifNull().continueWith(InvitationSettings.DEFAULT);
    }

    @Override
    public Uni<Void> save(InvitationSettings changed) {
        return settings.put(business(), business(), changed);
    }

    @Override
    public Uni<Invitation> byToken(String tokenHash) {
        return invitations.list(business(), Where.of("data->>'tokenHash' = ?", tokenHash), null)
                .map(l -> l.isEmpty() ? null : l.getFirst());
    }

    @Override
    public Uni<List<Invitation>> all() {
        return invitations.list(business(), Where.all(), LATEST_FIRST);
    }

    @Override
    public Uni<List<Invitation>> sentBy(String inviter) {
        return invitations.list(business(), Where.of("data->'inviter'->>'id' = ?", inviter), LATEST_FIRST);
    }

    @Override
    public Uni<List<Invitation>> sentTo(String addressKey) {
        return invitations.list(business(), Where.of("data->>'addressKey' = ?", addressKey), LATEST_FIRST);
    }

    @Override
    public Uni<List<Invitation>> usedBy(UUID customer) {
        return invitations.list(business(), Where.of("data->>'usedBy' = ?", customer.toString()), LATEST_FIRST);
    }

    @Override
    public Uni<Long> countSince(Instant from) {
        return invitations.count(business(), Where.of("(data->>'sentAt')::timestamptz >= ?", at(from)));
    }

    @Override
    public Uni<Boolean> add(Invitation invitation) {
        return invitations.putIfVersion(business(), invitation.id().toString(), invitation, 0)
                // the unique index on the address of the open ones: two sent at the same moment
                .onFailure(f -> f instanceof PgException e && UNIQUE_VIOLATION.equals(e.getSqlState())).recoverWithItem(false);
    }

    @Override
    public Uni<Invitation> change(UUID id, UnaryOperator<Invitation> change) {
        return invitations.update(business(), id.toString(), change);
    }

    @Override
    public Uni<Void> remove(UUID id) {
        return invitations.delete(business(), id.toString()).replaceWithVoid();
    }

    /** Across businesses: a rule of the platform's, the same for each; each one's documents are changed as its own. */
    @Override
    public Uni<Integer> forgetAddresses(Instant now) {
        var done = Where.of("data->>'address' is not null and (data->>'status' <> 'SENT' or (data->>'expiresAt')::timestamptz <= ?)", at(now));
        return invitations.acrossBusinesses(done, "id")
                .flatMap(found -> Multi.createFrom().iterable(found)
                        .onItem().transformToUniAndConcatenate(i -> invitations.update(i.tenant(), i.document().id(),
                                current -> current.addressNeeded(now) ? current : current.forgetAddress()))
                        .collect().asList().map(List::size));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private String business() {
        return tenant.current().value();
    }
}
