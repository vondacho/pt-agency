package ch.obya.pta.invoicing.infrastructure.external;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.invoicing.application.CustomerAccounts;
import ch.obya.pta.invoicing.domain.InvoicingProblem;

/** Customers' subscriptions, as held by pta-customer. */
@ApplicationScoped
public class CustomerAccountsAdapter implements CustomerAccounts {

    /** @param reason OVERLAP or TRIAL_TAKEN when not possible */
    public record Eligibility(boolean possible, LocalDate heldUntil, String reason) {
    }

    /** @param closing present when their account is closed */
    public record Customer(Email email, Closing closing) {
    }

    public record Closing(Instant at) {
    }

    public record Email(String address) {
    }

    public record Purchase(UUID articleId, LocalDate from) {
    }

    @Path("/customers/{id}")
    @org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
    @RegisterRestClient(configKey = "customer")
    @RegisterProvider(CallerSignature.class)
    public interface CustomerClient {
        @GET
        Uni<Customer> customer(@RestPath UUID id);

        @GET
        @Path("/purchases/eligibility")
        Uni<Eligibility> eligibility(@RestPath UUID id, @RestQuery UUID article, @RestQuery LocalDate from);

        @PUT
        @Path("/purchases/{payment}")
        Uni<Void> purchase(@RestPath UUID id, @RestPath String payment, Purchase purchase);
    }

    @RestClient
    CustomerClient client;

    @Override
    public Uni<CustomerAccounts.Eligibility> eligibility(UUID customer, UUID article, LocalDate from) {
        return client.eligibility(customer, article, from)
                .map(e -> new CustomerAccounts.Eligibility(e.possible(), e.heldUntil(), "TRIAL_TAKEN".equals(e.reason())))
                .onFailure().transform(f -> InvoicingProblem.ServiceUnavailable.toException("pta-customer", f.getMessage()).get());
    }

    @Override
    public Uni<Void> open(UUID customer) {
        return client.customer(customer)
                .onFailure().recoverWithNull()
                .invoke(c -> {
                    if (c != null && c.closing() != null) throw InvoicingProblem.AccountClosed.toException().get();
                })
                .replaceWithVoid();
    }

    @Override
    public Uni<Optional<String>> email(UUID customer) {
        return client.customer(customer)
                .map(c -> Optional.ofNullable(c.email()).map(Email::address));
    }

    @Override
    public Uni<Activation> purchase(UUID customer, UUID article, LocalDate from, UUID order) {
        return client.purchase(customer, order.toString(), new Purchase(article, from))
                .<Activation>replaceWith(new Activation.Done())
                .onFailure().recoverWithItem(f -> Refusals.failed("pta-customer", f));
    }
}
