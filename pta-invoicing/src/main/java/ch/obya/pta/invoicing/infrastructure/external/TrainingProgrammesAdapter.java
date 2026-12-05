package ch.obya.pta.invoicing.infrastructure.external;

import java.util.Map;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantHeadersFactory;
import ch.obya.pta.invoicing.application.CustomerAccounts;
import ch.obya.pta.invoicing.application.Programmes;

/** A programme bought: the customer's copy of the template, made by pta-training in the business of the order. */
@ApplicationScoped
public class TrainingProgrammesAdapter implements Programmes {

    public record Sold(UUID customer, UUID order) {
    }

    @Path("/programs")
    @RegisterRestClient(configKey = "training")
    @RegisterClientHeaders(TenantHeadersFactory.class)
    public interface TrainingClient {
        @POST
        @Path("/{template}/sold")
        Uni<Map<String, Object>> sold(@RestPath UUID template, Sold sold);
    }

    @RestClient
    TrainingClient client;

    @Override
    public Uni<CustomerAccounts.Activation> assign(UUID customer, UUID template, UUID order) {
        return client.sold(template, new Sold(customer, order))
                .<CustomerAccounts.Activation>replaceWith(new CustomerAccounts.Activation.Done())
                .onFailure().recoverWithItem(f -> {
                    var refused = f instanceof WebApplicationException wae && wae.getResponse().getStatus() < 500;
                    return new CustomerAccounts.Activation.Failed(f.getMessage(), !refused);
                });
    }
}
