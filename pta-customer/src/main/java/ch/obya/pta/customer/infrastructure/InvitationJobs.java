package ch.obya.pta.customer.infrastructure;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.jboss.logging.Logger;

import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.InvitationService;

/** Forgets, each day, the addresses of the invitations whose link no longer works. */
@ApplicationScoped
public class InvitationJobs {

    private static final Logger LOG = Logger.getLogger(InvitationJobs.class);

    @Inject
    InvitationService service;

    @Scheduled(identity = "forget-invited-addresses", every = "24h", delayed = "5m")
    Uni<Void> forgetAddresses() {
        return service.forgetAddresses()
                .invoke(n -> LOG.infof("Addresses of invitations forgotten: %d", n))
                .replaceWithVoid();
    }
}
