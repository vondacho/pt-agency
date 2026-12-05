package ch.obya.pta.workspace.agenda;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.edge.CurrentBusiness;
import ch.obya.pta.common.tenant.edge.TenantRegistry;
import ch.obya.pta.workspace.Problems;

/**
 * The signed-in coach: the businesses they coach for, and in each the instructor pta-booking has for their platform
 * account (the token's subject, the same in every business): each business says it by its own instructor naming the
 * account. The request's business comes first when they coach for it (its role, from the sign-in). Asked once per
 * request.
 */
@RequestScoped
public class Coach {

    public static final String ROLE = "coach";

    /** A business the coach works for, by its slug and name. */
    public record Business(String id, String name) {
    }

    @Inject
    SecurityIdentity identity;

    @Inject
    TenantContext tenant;

    @Inject
    CurrentBusiness current;

    @Inject
    @RestClient
    BookingClient booking;

    @Inject
    @RestClient
    TenantRegistry registry;

    private final Map<String, Uni<Optional<BookingClient.Instructor>>> instructors = new HashMap<>();

    /** The signed-in account's subject; empty without a token. */
    public Optional<String> account() {
        return identity.getPrincipal() instanceof JsonWebToken token ? Optional.ofNullable(token.getSubject()) : Optional.empty();
    }

    /** The request's business. */
    public String here() {
        return tenant.current().value();
    }

    private Uni<Map<String, BookingClient.Instructor>> engagements;

    /** Where the coach is an instructor, by business (pta-booking, across businesses). */
    private Uni<Map<String, BookingClient.Instructor>> engagements() {
        if (engagements == null) {
            var account = account();
            engagements = account.isEmpty() ? Uni.createFrom().item(Map.<String, BookingClient.Instructor>of())
                    : booking.engagements(account.get())
                            .map(list -> {
                                var byBusiness = new java.util.LinkedHashMap<String, BookingClient.Instructor>();
                                list.forEach(e -> byBusiness.putIfAbsent(e.business(), new BookingClient.Instructor(e.id(), e.name(), null)));
                                return (Map<String, BookingClient.Instructor>) byBusiness;
                            })
                            .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                            .memoize().indefinitely();
        }
        return engagements;
    }

    /**
     * The slugs of the businesses the coach coaches for: the request's first when they coach for it (its role), then
     * every other business whose instructor names their account.
     */
    public Uni<List<String>> businesses() {
        return engagements().map(found -> {
            var list = new ArrayList<String>();
            if (identity.hasRole(ROLE)) list.add(here());
            found.keySet().stream().filter(b -> !list.contains(b) && !b.equals(here())).sorted().forEach(list::add);
            return list;
        });
    }

    /** Whether the coach coaches for the business. */
    public Uni<Boolean> coaches(String business) {
        return businesses().map(list -> list.contains(business));
    }

    /** The business's name: the request's as registered, another's as pta-tenant tells (its slug if it cannot). */
    public Uni<Business> business(String id) {
        if (id.equals(here())) {
            return Uni.createFrom().item(new Business(id, current.business().map(b -> b.tenant().name()).orElse(id)));
        }
        return registry.tenant(id).map(t -> new Business(id, t.name()))
                .onFailure().recoverWithItem(new Business(id, id));
    }

    /** The instructor the coach is in this business; empty when they do not work for it. */
    public Uni<Optional<BookingClient.Instructor>> instructor() {
        return instructorIn(here());
    }

    /** The instructor the coach is in the business; empty when pta-booking has none for their account there. */
    public Uni<Optional<BookingClient.Instructor>> instructorIn(String business) {
        return instructors.computeIfAbsent(business, b -> engagements().map(found -> Optional.ofNullable(found.get(b))));
    }
}
