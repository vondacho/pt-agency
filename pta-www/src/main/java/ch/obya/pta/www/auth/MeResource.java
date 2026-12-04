package ch.obya.pta.www.auth;

import ch.obya.pta.www.me.CustomerClient;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/**
 * Who is signed in, for the SPA. Public: anonymous visitors get {@code authenticated: false}.
 */
@Path("/me")
@Produces(MediaType.APPLICATION_JSON)
public class MeResource {

    /**
     * @param linked   true when the account is linked to a participant, i.e. may book sessions
     * @param newcomer never a customer of the business, so offered its trial (anonymous or not linked: true)
     */
    public record Me(boolean authenticated, String name, boolean linked, boolean newcomer) {
    }

    @Inject
    Participant participant;

    @Inject
    @org.eclipse.microprofile.rest.client.inject.RestClient
    CustomerClient customers;

    @GET
    public io.smallrye.mutiny.Uni<Me> me() {
        if (!participant.signedIn()) return io.smallrye.mutiny.Uni.createFrom().item(new Me(false, null, false, true));
        var id = participant.id();
        if (id.isEmpty()) return io.smallrye.mutiny.Uni.createFrom().item(new Me(true, participant.displayName(), false, true));
        // pta-customer not answering: offered anyway, its rule refuses the trial to who has been a customer
        return customers.newcomer(id.get()).map(CustomerClient.Newcomer::newcomer)
                .onFailure().recoverWithItem(true)
                .map(newcomer -> new Me(true, participant.displayName(), true, newcomer));
    }
}
