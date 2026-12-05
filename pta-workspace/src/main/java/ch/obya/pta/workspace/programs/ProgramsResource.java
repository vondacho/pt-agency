package ch.obya.pta.workspace.programs;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.Problems;
import ch.obya.pta.workspace.agenda.Coach;
import ch.obya.pta.workspace.agenda.CustomerClient;
import ch.obya.pta.workspace.library.TrainingClient;

/**
 * The request's business's training programmes (pta-training's), for its coaches: a client's, the templates, all of
 * them with their client's name; built, assigned, copied, removed. The coach who creates one is its author.
 */
@Path("/programs")
@Produces(MediaType.APPLICATION_JSON)
public class ProgramsResource {

    private static final String UNAVAILABLE = "Programmes are temporarily unavailable.";

    @Inject
    @RestClient
    TrainingClient training;

    @Inject
    @RestClient
    CustomerClient customers;

    @Inject
    Coach coach;

    /** A client's (newest first), or the templates, or all of them; each with its client's name. */
    @GET
    public Uni<List<Map<String, Object>>> programs(@RestQuery UUID customer, @RestQuery boolean templates, @RestQuery String status) {
        return relay(training.programs(customer, templates ? Boolean.TRUE : null, status == null || status.isBlank() ? null : status))
                .flatMap(this::named);
    }

    @GET
    @Path("/{id}")
    public Uni<Map<String, Object>> program(@RestPath UUID id) {
        return relay(training.program(id));
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<Map<String, Object>> create(Map<String, Object> program) {
        if (program == null) throw Problems.problem(400, "The programme is required.");
        var written = new HashMap<>(program);
        written.put("author", author());
        return relay(training.createProgram(written));
    }

    @PUT
    @Path("/{id}")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Map<String, Object>> change(@RestPath UUID id, Map<String, Object> program) {
        if (program == null) throw Problems.problem(400, "The programme is required.");
        return relay(training.changeProgram(id, program));
    }

    /** A draft copy, for a client ({@code customer}) or as another template. */
    @POST
    @Path("/{id}/copy")
    @Consumes(MediaType.APPLICATION_JSON)
    @ResponseStatus(201)
    public Uni<Map<String, Object>> copy(@RestPath UUID id, Map<String, Object> copy) {
        var written = new HashMap<String, Object>();
        if (copy != null && copy.get("customer") != null) written.put("customer", copy.get("customer"));
        written.put("author", author());
        return relay(training.copyProgram(id, written));
    }

    @DELETE
    @Path("/{id}")
    @ResponseStatus(204)
    public Uni<Void> remove(@RestPath UUID id) {
        return relay(training.removeProgram(id));
    }

    private String author() {
        return coach.account().orElseThrow(() -> Problems.problem(401, "Sign in first."));
    }

    /** Each programme with its client's name (pta-customer's; absent when it cannot tell). */
    private Uni<List<Map<String, Object>>> named(List<Map<String, Object>> programs) {
        var here = coach.here();
        var ids = programs.stream().map(p -> (String) p.get("customer")).filter(java.util.Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return Uni.createFrom().item(programs);
        return Uni.join().all(ids.stream().map(id -> customers.customer(here, UUID.fromString(id))
                        .map(c -> Map.entry(id, name(c))).onFailure().recoverWithItem(Map.entry(id, ""))).toList())
                .andFailFast()
                .map(names -> {
                    var byId = new HashMap<String, String>();
                    names.forEach(e -> byId.put(e.getKey(), e.getValue()));
                    return programs.stream().map(p -> {
                        var named = new HashMap<>(p);
                        var n = byId.get((String) p.get("customer"));
                        if (n != null && !n.isEmpty()) named.put("customerName", n);
                        return (Map<String, Object>) named;
                    }).toList();
                });
    }

    private static String name(CustomerClient.Customer c) {
        var first = c.firstName() == null ? "" : c.firstName().content();
        var last = c.lastName() == null ? "" : c.lastName().content();
        return (first + " " + last).strip();
    }

    private static <T> Uni<T> relay(Uni<T> call) {
        return call.onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }
}
