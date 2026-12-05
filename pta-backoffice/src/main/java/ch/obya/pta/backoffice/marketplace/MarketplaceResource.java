package ch.obya.pta.backoffice.marketplace;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.backoffice.Problems;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.edge.CurrentBusiness;
import ch.obya.pta.common.tenant.edge.TenantRegistry;

/**
 * The business in the marketplace, for its owner: the packs of exercises it sells (priced in its currency) and who
 * bought them; the packs other businesses sell, bought through Stripe Checkout and paid to the seller; the packs it
 * holds. Served under {@code /api/marketplace}, the owner's only.
 */
@Path("/marketplace")
@Produces(MediaType.APPLICATION_JSON)
public class MarketplaceResource {

    static final String UNAVAILABLE = "The marketplace is temporarily unavailable.";
    /** What the owner writes of a pack: the price's currency is the business's. */
    private static final java.util.Set<String> PACK = java.util.Set.of("title", "description", "exercises", "price", "status");

    public record Link(String url) {
    }

    @Inject
    @RestClient
    TrainingClient training;

    @Inject
    @RestClient
    LicenceCheckoutClient checkouts;

    @Inject
    @RestClient
    TenantRegistry registry;

    @Inject
    CurrentBusiness current;

    @Inject
    TenantContext tenant;

    @Inject
    SecurityIdentity identity;

    // what the business sells

    @GET
    @Path("/packs")
    public Uni<List<Map<String, Object>>> packs() {
        return relay(training.packs());
    }

    /** Its exercises a pack may hold: those for sale. */
    @GET
    @Path("/exercises")
    public Uni<List<Map<String, Object>>> forSale() {
        return relay(training.exercises("FOR_SALE"));
    }

    @POST
    @Path("/packs")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<Map<String, Object>> create(Map<String, Object> pack) {
        return priced(pack).flatMap(p -> relay(training.create(p)));
    }

    @PUT
    @Path("/packs/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, Object>> change(@RestPath UUID id, Map<String, Object> pack) {
        return priced(pack).flatMap(p -> relay(training.change(id, p)));
    }

    @DELETE
    @Path("/packs/{id}")
    @ResponseStatus(204)
    public Uni<Void> remove(@RestPath UUID id) {
        return relay(training.remove(id));
    }

    /** Who bought its packs, with their names. */
    @GET
    @Path("/sales")
    public Uni<List<Map<String, Object>>> sales() {
        return relay(training.sales()).flatMap(l -> named(l, "buyer"));
    }

    // what others sell, and what it holds

    @GET
    @Path("/offers")
    public Uni<List<Map<String, Object>>> offers() {
        return relay(training.offers()).flatMap(l -> named(l, "seller"));
    }

    @GET
    @Path("/licences")
    public Uni<List<Map<String, Object>>> licences() {
        return relay(training.licences()).flatMap(l -> named(l, "seller"));
    }

    /** Where to pay for a pack: Stripe's checkout, on the seller's account; back here afterwards. */
    @POST
    @Path("/offers/{pack}/buy")
    public Uni<Link> buy(@RestPath UUID pack, @RestQuery String language) {
        var buyer = tenant.current().value();
        var page = current.publicUrl() + "/marketplace";
        var email = identity.getPrincipal() instanceof JsonWebToken token && token.getClaim("email") != null
                ? token.getClaim("email").toString() : null;
        return relay(training.anyPack(pack)).flatMap(p -> {
            var seller = String.valueOf(p.get("seller"));
            return checkouts.checkout(seller, new LicenceCheckoutClient.NewLicenceCheckout(buyer, pack, email,
                            page + "?order={order}&seller=" + seller, page + "?cancelled=1", language))
                    .onFailure().transform(f -> f instanceof jakarta.ws.rs.WebApplicationException wae && wae.getResponse().getStatus() == 503
                            ? Problems.problem(503, "This seller cannot take payments online yet.")
                            : Problems.relay(f, UNAVAILABLE))
                    .map(order -> new Link(String.valueOf(order.get("checkoutUrl"))));
        });
    }

    /** The order of a pack it bought (back from the checkout): pending, paid, held (ACTIVATED)… */
    @GET
    @Path("/orders/{id}")
    public Uni<Map<String, Object>> order(@RestPath UUID id, @RestQuery String seller) {
        if (seller == null || seller.isBlank()) throw Problems.problem(400, "The seller is required.");
        var buyer = tenant.current().value();
        return checkouts.order(seller, id, buyer).onFailure().transform(f -> Problems.relay(f, UNAVAILABLE))
                .map(o -> {
                    var kept = new HashMap<String, Object>();
                    for (var k : List.of("id", "status", "articleName", "amount", "currency")) kept.put(k, o.get(k));
                    return (Map<String, Object>) kept;
                });
    }

    /** What the owner wrote, priced in the business's currency (pta-tenant's); none when it cannot tell. */
    private Uni<Map<String, Object>> priced(Map<String, Object> pack) {
        if (pack == null) throw Problems.problem(400, "The pack is required.");
        var written = new HashMap<String, Object>();
        pack.forEach((k, v) -> { if (PACK.contains(k)) written.put(k, v); });
        return registry.tenant(tenant.current().value()).map(t -> t.currency()).onFailure().recoverWithNull()
                .map(currency -> {
                    if (currency != null) written.put("currency", currency.toUpperCase(java.util.Locale.ROOT));
                    return written;
                });
    }

    /** Each with the name of the business in {@code field} (pta-tenant's; the slug when it cannot tell). */
    private Uni<List<Map<String, Object>>> named(List<Map<String, Object>> list, String field) {
        var slugs = list.stream().map(m -> m.get(field)).filter(Objects::nonNull).map(Object::toString).distinct().toList();
        if (slugs.isEmpty()) return Uni.createFrom().item(list);
        return Uni.join().all(slugs.stream().map(s -> registry.tenant(s).map(t -> Map.entry(s, t.name()))
                        .onFailure().recoverWithItem(Map.entry(s, s))).toList()).andFailFast()
                .map(names -> {
                    var byId = new HashMap<String, String>();
                    names.forEach(e -> byId.put(e.getKey(), e.getValue()));
                    return list.stream().map(m -> {
                        var named = new HashMap<>(m);
                        if (m.get(field) != null) named.put(field + "Name", byId.get(m.get(field).toString()));
                        return (Map<String, Object>) named;
                    }).toList();
                });
    }

    private static <T> Uni<T> relay(Uni<T> call) {
        return call.onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }
}
