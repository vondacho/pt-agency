package ch.obya.pta.invoicing.infrastructure.external;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.WebApplicationException;

import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.invoicing.application.CustomerAccounts;
import ch.obya.pta.invoicing.application.Licences;
import ch.obya.pta.invoicing.domain.InvoicingProblem;

/** Packs and licences, as held by pta-training: the buyer named in each call about its licences. */
@ApplicationScoped
public class TrainingLicencesAdapter implements Licences {

    public record Licence(UUID pack, String seller) {
    }

    public record Grant(UUID pack, UUID order) {
    }

    @Path("/")
    @RegisterRestClient(configKey = "training")
    @RegisterProvider(CallerSignature.class)
    public interface TrainingClient {
        @GET
        @Path("/platform/packs/{id}")
        Uni<Pack> pack(@HeaderParam(TenantContext.HEADER) String seller, @RestPath UUID id);

        @GET
        @Path("/licences")
        Uni<List<Licence>> licences(@HeaderParam(TenantContext.HEADER) String buyer);

        @POST
        @Path("/licences")
        Uni<Licence> grant(@HeaderParam(TenantContext.HEADER) String buyer, Grant grant);
    }

    @RestClient
    TrainingClient client;

    @Inject
    TenantContext tenant;

    @Override
    public Uni<Pack> pack(UUID id) {
        return client.pack(tenant.current().value(), id).onFailure().transform(f -> f instanceof WebApplicationException wae && wae.getResponse().getStatus() == 404
                ? InvoicingProblem.UnknownPack.toException(id).get()
                : InvoicingProblem.ServiceUnavailable.toException("pta-training", f.getMessage()).get());
    }

    @Override
    public Uni<Boolean> holds(String buyer, UUID pack) {
        return client.licences(buyer).map(l -> l.stream().anyMatch(x -> pack.equals(x.pack())))
                .onFailure().transform(f -> InvoicingProblem.ServiceUnavailable.toException("pta-training", f.getMessage()).get());
    }

    @Override
    public Uni<CustomerAccounts.Activation> grant(String buyer, UUID pack, UUID order) {
        return client.grant(buyer, new Grant(pack, order))
                .<CustomerAccounts.Activation>replaceWith(new CustomerAccounts.Activation.Done())
                .onFailure().recoverWithItem(f -> Refusals.failed("pta-training", f));
    }
}
