package ch.obya.pta.backoffice.customers;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

/** Customers (participants), their subscriptions and subscription requests, as held by pta-customer. */
@RegisterRestClient(configKey = "customer")
@org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
@Path("/")
public interface CustomerClient {

    /** pta-customer's representation, value objects included. */
    record Customer(Ref id, String salutation, Content firstName, Content lastName, Birth birth, String gender,
                    Address delivery, Address billing, Email email, Phone phone, String notes) {
    }

    record Ref(UUID id) {
    }

    record Content(String content) {
    }

    record Birth(LocalDate date) {
    }

    record Email(String address) {
    }

    record Phone(String number) {
    }

    record Address(String streetNo, String zip, String city, String region, String country) {
    }

    record Subscription(Ref id, Ref articleId, Validity validity, Quota quota, Integer credits) {
    }

    record Validity(LocalDate from, LocalDate to) {
    }

    record Quota(Integer min, Integer max) {
    }

    record SubscriptionRequest(UUID id, UUID articleId, Instant requestedAt, String status, UUID subscription) {
    }

    /** A request with its customer. */
    record DeskRequest(UUID id, UUID articleId, Instant requestedAt, String status, UUID subscription,
                       UUID customerId, String firstName, String lastName, String email) {
    }

    @GET
    @Path("/customers")
    Uni<List<Customer>> customers();

    @GET
    @Path("/customers/{id}")
    Uni<Customer> customer(@RestPath UUID id);

    /** All the customer's subscriptions, past ones included. */
    @GET
    @Path("/customers/{id}/subscriptions")
    Uni<List<Subscription>> subscriptions(@RestPath UUID id);

    @GET
    @Path("/customers/{id}/subscription-requests")
    Uni<List<SubscriptionRequest>> requests(@RestPath UUID id);

    /** @param status PENDING (default), CONFIRMED or CANCELLED */
    @GET
    @Path("/subscription-requests")
    Uni<List<DeskRequest>> deskRequests(@RestQuery String status);

    /** Confirms a request once paid: the subscription starts on {@code from} (default today). */
    @POST
    @Path("/customers/{id}/subscription-requests/{request}/confirmation")
    Uni<SubscriptionRequest> confirm(@RestPath UUID id, @RestPath UUID request, @RestQuery LocalDate from);

    @DELETE
    @Path("/customers/{id}/subscription-requests/{request}")
    Uni<SubscriptionRequest> cancel(@RestPath UUID id, @RestPath UUID request);
}
