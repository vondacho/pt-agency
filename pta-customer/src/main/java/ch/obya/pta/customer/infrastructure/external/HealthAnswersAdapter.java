package ch.obya.pta.customer.infrastructure.external;

import java.time.Instant;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.common.tenant.TenantHeadersFactory;
import ch.obya.pta.customer.application.HealthAnswers;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.CustomerId;

/** A client's training profile, in pta-training: these addresses alone, which read nothing. */
@ApplicationScoped
public class HealthAnswersAdapter implements HealthAnswers {

    @RestClient
    TrainingClient client;

    @Override
    public Uni<Void> erase(CustomerId id, Instant before) {
        return client.close(id.id(), new Closing(before))
                .onFailure().transform(f -> CustomerProblem.ServiceUnavailable.toException("pta-training", f.getMessage()).get());
    }

    @Override
    public Uni<Void> forget(CustomerId id) {
        return client.forget(id.id()).onFailure().transform(f -> CustomerProblem.ServiceUnavailable.toException("pta-training", f.getMessage()).get());
    }

    public record Closing(Instant before) {
    }

    @Path("/customers/{id}")
    @RegisterClientHeaders(TenantHeadersFactory.class)
    @RegisterRestClient(configKey = "training")
    @RegisterProvider(CallerSignature.class)
    public interface TrainingClient {
        @POST
        @Path("/closure")
        Uni<Void> close(@RestPath UUID id, Closing closing);

        @POST
        @Path("/erasure")
        Uni<Void> forget(@RestPath UUID id);
    }
}
