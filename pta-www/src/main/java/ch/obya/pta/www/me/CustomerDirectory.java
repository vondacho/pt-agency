package ch.obya.pta.www.me;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

/** Finding and creating customers in pta-customer, for the sign-up of participants. */
@RegisterRestClient(configKey = "customer")
@org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
@Path("/customers")
public interface CustomerDirectory {

    record Found(CustomerClient.Ref id) {
    }

    record Birth(LocalDate date) {
    }

    /** pta-customer's representation of a new customer, value objects included. */
    record NewCustomer(String salutation, CustomerClient.Content firstName, CustomerClient.Content lastName, Birth birth,
                       String gender, CustomerClient.Address delivery, CustomerClient.Email email,
                       CustomerClient.Phone phone, String notes) {
    }

    /** @param email {@code eq:<address>} */
    @GET
    Uni<List<Found>> byEmail(@RestQuery String email);

    @POST
    Uni<CustomerClient.Ref> create(NewCustomer customer);
}
