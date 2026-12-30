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

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.storage.Documents;
import ch.obya.pta.storage.Where;

/** Gifts in PostgreSQL: one row each. */
@ApplicationScoped
@UnlessBuildProfile("mongodb")
public class PgGiftRepository implements GiftRepository {

    private static final String LATEST_FIRST = "(data->>'createdAt')::timestamptz desc, id";

    @Inject
    Pool pool;

    @Inject
    ObjectMapper json;

    @Inject
    TenantContext tenant;

    private Documents<Gift> gifts;

    @PostConstruct
    void init() {
        gifts = new Documents<>(pool, json, "customer", "gift", Gift.class);
    }

    @Override
    public Uni<Gift> findOne(UUID id) {
        return gifts.find(business(), id.toString());
    }

    @Override
    public Uni<Gift> byToken(String tokenHash) {
        return gifts.list(business(), Where.of("data->>'tokenHash' = ?", tokenHash), null)
                .map(l -> l.isEmpty() ? null : l.getFirst());
    }

    @Override
    public Uni<List<Gift>> all() {
        return gifts.list(business(), Where.all(), LATEST_FIRST);
    }

    @Override
    public Uni<List<Gift>> givenBy(String giver) {
        return gifts.list(business(), Where.of("data->'giver'->>'id' = ?", giver), LATEST_FIRST);
    }

    @Override
    public Uni<List<Gift>> usedBy(UUID customer) {
        return gifts.list(business(), Where.of("data->>'usedBy' = ?", customer.toString()), LATEST_FIRST);
    }

    @Override
    public Uni<Long> countSentSince(Instant from) {
        return gifts.count(business(), Where.of("(data->>'sentAt')::timestamptz >= ?", at(from)));
    }

    @Override
    public Uni<Void> add(Gift gift) {
        return gifts.put(business(), gift.id().toString(), gift);
    }

    @Override
    public Uni<Gift> change(UUID id, UnaryOperator<Gift> change) {
        return gifts.update(business(), id.toString(), change);
    }

    @Override
    public Uni<Void> remove(UUID id) {
        return gifts.delete(business(), id.toString()).replaceWithVoid();
    }

    /** Across businesses: a rule of the platform's, the same for each; each one's documents are changed as its own. */
    @Override
    public Uni<Integer> forgetAddresses(Instant now) {
        var done = Where.of("data->>'address' is not null and (data->>'status' in ('USED', 'CANCELLED') or (data->>'expiresAt')::timestamptz <= ?)", at(now));
        return gifts.acrossBusinesses(done, "id")
                .flatMap(found -> Multi.createFrom().iterable(found)
                        .onItem().transformToUniAndConcatenate(g -> gifts.update(g.tenant(), g.document().id(),
                                current -> current.addressNeeded(now) ? current : current.forgetAddress()))
                        .collect().asList().map(List::size));
    }

    @Override
    public Uni<Integer> removeUnpaid(Instant before) {
        var unpaid = Where.of("data->>'status' = 'UNPAID' and (data->>'createdAt')::timestamptz < ?", at(before));
        return gifts.tenantsWhere(unpaid)
                .flatMap(found -> Multi.createFrom().iterable(found)
                        .onItem().transformToUniAndConcatenate(business -> gifts.deleteWhere(business, unpaid))
                        .collect().asList().map(l -> l.stream().mapToInt(Long::intValue).sum()));
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private String business() {
        return tenant.current().value();
    }
}
