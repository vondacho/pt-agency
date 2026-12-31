package ch.obya.pta.customer.application;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.aggregate.Gift;
import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.vo.Closure;
import ch.obya.pta.customer.domain.vo.CustomerId;

/**
 * Forgets who left long ago ({@code pta.closure.kept}), each day: first who they were, here and for good, then their name on
 * what they offered, then what pta-booking and pta-training know of them. What they bought, and their id on it, stays. Who
 * does not answer is asked again the next day. Sooner for who asks for it: the owner has them forgotten at once.
 */
@ApplicationScoped
public class ErasureService {

    private static final Logger LOG = Logger.getLogger(ErasureService.class);

    @Inject
    CustomerRepository customers;
    @Inject
    GiftRepository gifts;
    @Inject
    InvitationRepository invitations;
    @Inject
    ClientBookings bookings;
    @Inject
    HealthAnswers training;
    @Inject
    CustomerService customerService;
    @Inject
    Tenants tenants;
    @Inject
    TenantContext tenant;

    /** How long who they were is kept once the account is closed. */
    @ConfigProperty(name = "pta.closure.kept")
    Period kept;

    /** How long the owner waits for the others. */
    private static final Duration PATIENCE = Duration.ofSeconds(4);

    /** Before the time, as they asked: who they were is erased at once, here; the rest too, or by the next days. */
    public Uni<Void> forgetNow(CustomerId id) {
        return customerService.findOne(id)
                .flatMap(x -> customers.change(id, c -> c.eraseAtOnce(now())))
                .flatMap(client -> client.closure().forgotten() ? Uni.createFrom().voidItem() : everywhereSoon(id, client));
    }

    /** The owner waits for a few seconds at most: the rest goes on without them. */
    private Uni<Void> everywhereSoon(CustomerId id, Customer client) {
        var forgetting = tenants.run(tenant.current(), () -> orTomorrow(id, everywhere(id, client))).subscribeAsCompletionStage();
        // one of its own: giving up waiting stops nothing
        return Uni.createFrom().completionStage(() -> forgetting.thenApply(x -> x))
                .ifNoItem().after(PATIENCE).recoverWithItem(false)
                .replaceWithVoid();
    }

    /** For every business; how many are forgotten everywhere. */
    public Uni<Integer> forget() {
        // the clients read until which day: on that day, not before
        var due = LocalDate.now(News.ZONE).minus(kept).plusDays(1).atStartOfDay(News.ZONE).toInstant();
        return customers.closuresToForget(due).flatMap(all -> Multi.createFrom().iterable(all)
                .onItem().transformToUniAndConcatenate(c -> tenants.run(TenantId.of(c.business()), () -> forget(c.customer(), due)))
                .collect().asList().map(l -> (int) l.stream().filter(done -> done).count()));
    }

    /** One that fails keeps the others from nothing. */
    private Uni<Boolean> forget(CustomerId id, Instant due) {
        return orTomorrow(id, customers.change(id, c -> c.closed() && c.closure().at().isBefore(due) ? c.erase(now()) : c)
                // opened again at that very moment: they stay who they are
                .flatMap(client -> client.erased() ? everywhere(id, client) : Uni.createFrom().item(false)));
    }

    private static Uni<Boolean> orTomorrow(CustomerId id, Uni<Boolean> work) {
        return work.onFailure().recoverWithItem(f -> {
            LOG.warnf("%s is still to be forgotten, tomorrow again: %s", id.id(), f.getMessage());
            return false;
        });
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    private Uni<Boolean> everywhere(CustomerId id, Customer client) {
        return offered(id)
                .chain(() -> bookings.forget(id))
                .chain(() -> training.forget(id))
                .chain(() -> customers.change(id, c -> c.settling(client.closure().at(), Closure::forgottenEverywhere)))
                .replaceWith(true);
    }

    private Uni<Void> offered(CustomerId id) {
        var them = id.id().toString();
        return gifts.givenBy(them)
                .flatMap(all -> each(all, g -> gifts.change(g.id(), Gift::forgetGiver)))
                .chain(() -> gifts.usedBy(id.id()))
                .flatMap(all -> each(all, g -> gifts.change(g.id(), Gift::forgetMessage)))
                .chain(() -> invitations.sentBy(them))
                .flatMap(all -> each(all, i -> invitations.change(i.id(), Invitation::forgetInviter)));
    }

    private static <T> Uni<Void> each(List<T> all, Function<T, Uni<? extends T>> change) {
        return Multi.createFrom().iterable(all).onItem().transformToUniAndConcatenate(change).collect().asList().replaceWithVoid();
    }
}
