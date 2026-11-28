package ch.obya.pta.backoffice.customers;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.backoffice.Problems;
import ch.obya.pta.backoffice.shop.ArticleNames;

/**
 * The subscription requests waiting at the desk: a participant asked for a subscription or pass in the shop and pays
 * at the desk; the staff confirms it once paid (the subscription starts) or turns it down.
 */
@Path("/subscription-requests")
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
public class DeskRequestResource {

    static final String UNAVAILABLE = "The subscription requests are temporarily unavailable.";

    public record DeskRequestView(UUID id, UUID customerId, String customerName, String email, UUID articleId,
                                  String articleName, Instant requestedAt) {
    }

    @RestClient
    CustomerClient customers;

    @Inject
    ArticleNames articles;

    /** The pending requests, oldest first. */
    @GET
    public Uni<List<DeskRequestView>> pending() {
        return customers.deskRequests("PENDING")
                .flatMap(requests -> articles.all().map(names -> requests.stream()
                        .map(r -> new DeskRequestView(r.id(), r.customerId(),
                                String.join(" ", nonNull(r.firstName()), nonNull(r.lastName())).trim(), r.email(),
                                r.articleId(), names.get(r.articleId()), r.requestedAt()))
                        .toList()))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    /** Confirms the request, paid at the desk: the subscription starts on {@code from} (default today). */
    @POST
    @Path("/{customer}/{request}/confirmation")
    public Uni<CustomerClient.SubscriptionRequest> confirm(@RestPath UUID customer, @RestPath UUID request, @RestQuery LocalDate from) {
        return customers.confirm(customer, request, from).onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    /** Turns the request down (e.g. never paid). */
    @DELETE
    @Path("/{customer}/{request}")
    public Uni<CustomerClient.SubscriptionRequest> turnDown(@RestPath UUID customer, @RestPath UUID request) {
        return customers.cancel(customer, request).onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
