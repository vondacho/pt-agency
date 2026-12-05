package ch.obya.pta.workspace.profiles;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.Problems;
import ch.obya.pta.workspace.agenda.Coach;
import ch.obya.pta.workspace.agenda.CustomerClient;
import ch.obya.pta.workspace.library.TrainingClient;

/**
 * Clients' training profiles (their anamneses, pta-training's), for the coaches of their business: those to review, a
 * client's with its history and how the library fits them, and the coach's review. Health data: only in a business the
 * coach coaches for (the request's, or another of theirs named by {@code business}), never listed across businesses.
 */
@Path("/profiles")
@Produces(MediaType.APPLICATION_JSON)
public class ProfilesResource {

    private static final String UNAVAILABLE = "Training profiles are temporarily unavailable.";
    /** What a coach completes in a review. */
    private static final Set<String> REVIEW = Set.of("goals", "level", "sessionsPerWeek", "minutesPerSession",
            "equipment", "conditions", "injuries", "medications", "notes", "reviewNotes");

    /** A profile to review: whose, since when, and whether a doctor should be seen first. */
    public record ToReview(UUID customer, String name, Object submittedAt, Object doctorFirst) {
    }

    @Inject
    @RestClient
    TrainingClient training;

    @Inject
    @RestClient
    CustomerClient customers;

    @Inject
    Coach coach;

    /** The request's business's profiles not reviewed yet, the oldest first, with their client's name. */
    @GET
    @Path("/to-review")
    public Uni<List<ToReview>> toReview() {
        var here = coach.here();
        return training.toReview(here)
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE))
                .flatMap(list -> list.isEmpty() ? Uni.createFrom().item(List.<ToReview>of())
                        : Uni.join().all(list.stream().map(a -> {
                            var id = UUID.fromString((String) a.get("customer"));
                            return name(here, id).map(n -> new ToReview(id, n, a.get("submittedAt"), a.get("doctorFirst")));
                        }).toList()).andFailFast());
    }

    /**
     * A client's profile: who they are, their current version (none: {@code anamnesis} absent), its history and how each
     * exercise of the library fits them.
     */
    @GET
    @Path("/{customer}")
    public Uni<Map<String, Object>> profile(@RestPath UUID customer, @RestQuery String business) {
        return in(business).flatMap(b -> Uni.combine().all().unis(
                        customers.customer(b, customer).onFailure().recoverWithNull(),
                        training.anamnesis(b, customer).onFailure(ProfilesResource::notFound).recoverWithNull(),
                        training.history(b, customer),
                        training.fittings(b, customer).onFailure(ProfilesResource::notFound).recoverWithItem(List.of()))
                .asTuple()
                .map(t -> {
                    var view = new HashMap<String, Object>();
                    view.put("customer", customer);
                    view.put("business", b);
                    var c = t.getItem1();
                    if (c != null) {
                        view.put("name", CustomerName.of(c));
                        if (c.email() != null) view.put("email", c.email().address());
                        if (c.phone() != null) view.put("phone", c.phone().number());
                    }
                    if (t.getItem2() != null) view.put("anamnesis", t.getItem2());
                    view.put("history", t.getItem3().stream().map(ProfilesResource::summary).toList());
                    view.put("fittings", t.getItem4());
                    return (Map<String, Object>) view;
                })
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE)));
    }

    /** The coach's review, completing the profile; they are its reviewer. */
    @POST
    @Path("/{customer}/review")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, Object>> review(@RestPath UUID customer, @RestQuery String business, Map<String, Object> review) {
        if (review == null) throw Problems.problem(400, "The review is required.");
        var account = coach.account().orElseThrow(() -> Problems.problem(401, "Sign in first."));
        var written = new HashMap<String, Object>();
        review.forEach((k, v) -> { if (REVIEW.contains(k)) written.put(k, v); });
        written.put("coach", account);
        return in(business).flatMap(b -> training.review(b, customer, written))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    /** The business: the request's, or another the coach coaches for; else 404. */
    private Uni<String> in(String business) {
        if (business == null || business.isBlank() || business.equals(coach.here())) return Uni.createFrom().item(coach.here());
        return coach.coaches(business).map(yes -> {
            if (!yes) throw Problems.problem(404, "Not a client of a business you coach for.");
            return business;
        });
    }

    private Uni<String> name(String business, UUID id) {
        return customers.customer(business, id).map(CustomerName::of).onFailure().recoverWithNull();
    }

    /** A version in the history: when, by whom, reviewed or not. */
    private static Map<String, Object> summary(Map<String, Object> version) {
        var s = new HashMap<String, Object>();
        for (var key : List.of("version", "submittedAt", "review", "doctorFirst", "reviewed")) {
            if (version.get(key) != null) s.put(key, version.get(key));
        }
        return s;
    }

    private static boolean notFound(Throwable f) {
        return f instanceof WebApplicationException e && e.getResponse().getStatus() == 404;
    }

    /** "First Last", from pta-customer. */
    static final class CustomerName {
        private CustomerName() {
        }

        static String of(CustomerClient.Customer c) {
            var first = c.firstName() == null ? "" : c.firstName().content();
            var last = c.lastName() == null ? "" : c.lastName().content();
            var name = (first + " " + last).strip();
            return name.isEmpty() ? null : name;
        }
    }
}
