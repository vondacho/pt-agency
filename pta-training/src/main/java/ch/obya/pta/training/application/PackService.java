package ch.obya.pta.training.application;

import ch.obya.pta.training.domain.Purchase;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Licence;
import ch.obya.pta.training.domain.Pack;
import ch.obya.pta.training.domain.Vocabulary;

/**
 * Packs of exercises sold between businesses: the current business's packs and who bought them, the packs others
 * publish, and the licences paid packs grant (pta-invoicing tells, once paid). A pack is also sold to the business's
 * customers, by an article of its shop: they open its exercises in their account.
 */
@ApplicationScoped
public class PackService {

    /** A pack offered in the marketplace: its seller, its exercises as they are now, whether the business holds it. */
    public record Offer(Pack pack, String seller, List<Exercise> exercises, boolean held) {
    }

    @Inject
    TenantContext tenant;

    @Inject
    PackRepository packs;

    @Inject
    LicenceRepository licences;

    @Inject
    PurchaseRepository purchases;

    @Inject
    ExerciseRepository exercises;

    @Inject
    MarketplaceRepository marketplace;

    public Uni<List<Pack>> packs() {
        return packs.all();
    }

    public Uni<Pack> one(UUID id) {
        return packs.findOne(id).onItem().ifNull().failWith(() -> new NotFoundException("No pack " + id));
    }

    public Uni<Pack> create(Pack draft) {
        return forSale(new Pack(UUID.randomUUID(), draft.title(), draft.description(), draft.exercises(), draft.price(),
                draft.currency(), draft.status(), Instant.now())).flatMap(packs::save);
    }

    /** Changes it; publishing or withdrawing it is changing its status. Those who bought it keep what they bought. */
    public Uni<Pack> change(UUID id, Pack changes) {
        return one(id).flatMap(current -> forSale(new Pack(id, changes.title(), changes.description(), changes.exercises(),
                changes.price(), changes.currency(), changes.status(), Instant.now()))).flatMap(packs::save);
    }

    /** Removes a pack never sold; a pack sold is withdrawn instead (its buyers keep it). */
    public Uni<Void> remove(UUID id) {
        return Uni.combine().all().unis(licences.sales(), purchases.sold(id)).asTuple().flatMap(sold -> {
            if (sold.getItem2() || sold.getItem1().stream().anyMatch(s -> s.licence().pack().equals(id))) {
                return Uni.createFrom().failure(new IllegalArgumentException("This pack was sold: withdraw it instead."));
            }
            return packs.remove(id).map(removed -> {
                if (!removed) throw new NotFoundException("No pack " + id);
                return (Void) null;
            });
        });
    }

    public Uni<List<LicenceRepository.Sale>> sales() {
        return licences.sales();
    }

    /** The packs other businesses publish, with their exercises and whether the business holds them already. */
    public Uni<List<Offer>> offers() {
        return licences.held().flatMap(held -> marketplace.publishedPacks(here()).flatMap(offered -> {
            var ids = offered.stream().flatMap(o -> o.pack().exercises().stream()).collect(Collectors.toSet());
            return marketplace.of(ids, ExerciseRepository.Search.all()).map(found -> {
                var byId = found.stream().collect(Collectors.toMap(s -> s.exercise().id(), s -> s.exercise()));
                return offered.stream().map(o -> new Offer(o.pack(), o.seller(),
                        o.pack().exercises().stream().map(byId::get).filter(java.util.Objects::nonNull).toList(),
                        held.stream().anyMatch(l -> l.pack().equals(o.pack().id())))).toList();
            });
        }));
    }

    /** Any business's pack, with its seller (the platform's query: pta-invoicing prices a checkout with it). */
    public Uni<MarketplaceRepository.Offered> anyPack(UUID id) {
        return marketplace.pack(id).onItem().ifNull().failWith(() -> new NotFoundException("No pack " + id));
    }

    public Uni<List<Licence>> held() {
        return licences.held();
    }

    /**
     * Grants the current business the pack, paid with {@code order}: its exercises as they are now. Once per pack: a
     * licence held already is answered as it is. Its own packs are not the business's to buy; one with no exercise left
     * is refused for good (the payment is given back).
     */
    public Uni<Licence> grant(UUID pack, UUID order) {
        return licences.heldOf(pack).flatMap(existing -> existing != null ? Uni.createFrom().item(existing)
                : anyPack(pack).flatMap(o -> {
                    if (o.seller().equals(here())) return Uni.createFrom().failure(new IllegalArgumentException("A business does not buy its own pack."));
                    return left(o.pack()).flatMap(x -> licences.add(new Licence(pack, o.seller(), o.pack().title(),
                            java.util.Set.copyOf(o.pack().exercises()), order, Instant.now())));
                }));
    }

    /** A pack a customer bought, with its exercises as the library has them now, in the pack's order. */
    public record Held(Purchase purchase, List<Exercise> exercises) {
    }

    /**
     * Opens one of the business's packs to the customer who paid for it with {@code order}: its exercises as they are
     * now, whether or not other businesses can buy it. Once per customer and pack: what they hold is answered as it is.
     * Refused for good when none is left: the payment is given back.
     */
    public Uni<Purchase> sold(UUID pack, UUID customer, UUID order) {
        return one(pack).flatMap(p -> purchases.of(customer).flatMap(bought -> bought.stream().filter(b -> b.pack().equals(pack)).findFirst()
                .map(held -> Uni.createFrom().item(held))
                .orElseGet(() -> left(p).flatMap(x -> purchases.add(
                        new Purchase(customer, pack, p.title(), p.description(), p.exercises(), order, Instant.now()))))));
    }

    /** Refuses, for good, to sell a pack none of whose exercises is left. */
    private Uni<Void> left(Pack pack) {
        return marketplace.of(pack.exercises(), ExerciseRepository.Search.all()).map(found -> {
            if (found.isEmpty()) throw new Refused(Refused.Reason.NOTHING_LEFT, "None of this pack's exercises is left.");
            return null;
        });
    }

    /** The packs the customer bought, the latest first. */
    public Uni<List<Held>> boughtBy(UUID customer) {
        return purchases.of(customer).flatMap(list -> list.isEmpty() ? Uni.createFrom().item(List.<Held>of())
                : exercises.find(ExerciseRepository.Search.all()).map(own -> {
                    var byId = own.stream().collect(Collectors.toMap(Exercise::id, e -> e));
                    return list.stream().map(p -> new Held(p, p.exercises().stream().map(byId::get)
                            .filter(java.util.Objects::nonNull).toList())).toList();
                }));
    }

    /** Refuses exercises that are not the business's own, for sale; a pack is withdrawn whatever became of them. */
    private Uni<Pack> forSale(Pack pack) {
        if (pack.exercises().isEmpty() || pack.status() == Pack.Status.WITHDRAWN) return Uni.createFrom().item(pack);
        return exercises.find(new ExerciseRepository.Search(null, null, null, null, null, Vocabulary.Visibility.FOR_SALE)).map(own -> {
            var ids = own.stream().map(Exercise::id).collect(Collectors.toSet());
            var not = pack.exercises().stream().filter(e -> !ids.contains(e)).toList();
            if (!not.isEmpty()) throw new IllegalArgumentException("A pack holds the business's exercises for sale only: " + not);
            return pack;
        });
    }

    private String here() {
        return tenant.current().value();
    }
}
