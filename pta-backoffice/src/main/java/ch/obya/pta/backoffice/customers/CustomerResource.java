package ch.obya.pta.backoffice.customers;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.backoffice.Problems;
import ch.obya.pta.backoffice.shop.ArticleNames;

/** The customers: a searchable list, and each one with its subscriptions and requests. */
@Path("/customers")
@Produces({MediaType.APPLICATION_JSON, "application/problem+json"})
public class CustomerResource {

    static final String UNAVAILABLE = "The customers are temporarily unavailable.";

    public record CustomerRow(UUID id, String firstName, String lastName, String email, String phone, String city) {
    }

    public record CustomerDetail(UUID id, String salutation, String firstName, String lastName, LocalDate birth,
                                 String gender, String email, String phone, Address delivery, Address billing,
                                 String notes, List<SubscriptionRow> subscriptions, List<RequestRow> requests) {
    }

    public record Address(String streetNo, String zip, String city, String region, String country) {
        static Address from(CustomerClient.Address a) {
            return a == null ? null : new Address(a.streetNo(), a.zip(), a.city(), a.region(), a.country());
        }
    }

    /** @param active whether the subscription is valid today */
    public record SubscriptionRow(UUID id, UUID articleId, String articleName, LocalDate from, LocalDate to,
                                  Integer quotaMax, Integer credits, boolean active) {
    }

    public record RequestRow(UUID id, UUID articleId, String articleName, Instant requestedAt, String status) {
    }

    @RestClient
    CustomerClient customers;

    @Inject
    ArticleNames articles;

    /**
     * Customers by last and first name. {@code q} keeps those whose name, e-mail or phone contains it (ignoring case);
     * the agency's customers are few enough to be filtered here.
     */
    @GET
    public Uni<List<CustomerRow>> list(@RestQuery String q) {
        var needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        return customers.customers()
                .map(list -> list.stream().map(CustomerResource::row)
                        .filter(c -> needle.isEmpty() || matches(c, needle))
                        .sorted(Comparator.comparing((CustomerRow c) -> lower(c.lastName())).thenComparing(c -> lower(c.firstName())))
                        .toList())
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    @GET
    @Path("/{id}")
    public Uni<CustomerDetail> get(@RestPath UUID id) {
        var today = LocalDate.now();
        return customers.customer(id)
                .flatMap(c -> customers.subscriptions(id).flatMap(subscriptions -> customers.requests(id)
                        .flatMap(requests -> articles.all().map(names -> detail(c, subscriptions, requests, names, today)))))
                .onFailure().transform(f -> Problems.relay(f, UNAVAILABLE));
    }

    private static CustomerDetail detail(CustomerClient.Customer c, List<CustomerClient.Subscription> subscriptions,
                                         List<CustomerClient.SubscriptionRequest> requests, Map<UUID, String> names, LocalDate today) {
        var subscriptionRows = subscriptions.stream().map(s -> {
                    var article = s.articleId() == null ? null : s.articleId().id();
                    var from = s.validity() == null ? null : s.validity().from();
                    var to = s.validity() == null ? null : s.validity().to();
                    return new SubscriptionRow(s.id() == null ? null : s.id().id(), article, names.get(article), from, to,
                            s.quota() == null ? null : s.quota().max(), s.credits(),
                            from != null && !from.isAfter(today) && (to == null || !to.isBefore(today)));
                })
                .sorted(Comparator.comparing(SubscriptionRow::from, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        var requestRows = requests.stream()
                .map(r -> new RequestRow(r.id(), r.articleId(), names.get(r.articleId()), r.requestedAt(), r.status()))
                .toList();
        return new CustomerDetail(c.id() == null ? null : c.id().id(), c.salutation(), text(c.firstName()), text(c.lastName()),
                c.birth() == null ? null : c.birth().date(), c.gender(),
                c.email() == null ? null : c.email().address(), c.phone() == null ? null : c.phone().number(),
                Address.from(c.delivery()), Address.from(c.billing()), c.notes(), subscriptionRows, requestRows);
    }

    static CustomerRow row(CustomerClient.Customer c) {
        return new CustomerRow(c.id() == null ? null : c.id().id(), text(c.firstName()), text(c.lastName()),
                c.email() == null ? null : c.email().address(), c.phone() == null ? null : c.phone().number(),
                c.delivery() == null ? null : c.delivery().city());
    }

    private static boolean matches(CustomerRow c, String needle) {
        return lower(c.firstName()).contains(needle) || lower(c.lastName()).contains(needle)
                || lower((c.firstName() == null ? "" : c.firstName()) + " " + (c.lastName() == null ? "" : c.lastName())).contains(needle)
                || lower(c.email()).contains(needle) || lower(c.phone()).replace(" ", "").contains(needle.replace(" ", ""));
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String text(CustomerClient.Content content) {
        return content == null ? null : content.content();
    }
}
