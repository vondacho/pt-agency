package ch.obya.pta.www.pay;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.mutiny.Uni;

/** Whether online payment is offered: pta-invoicing reachable and configured. Remembered for a minute. */
@ApplicationScoped
public class OnlinePayment {

    static final Duration REMEMBERED = Duration.ofMinutes(1);

    private record Known(boolean available, Instant at) {
    }

    private final AtomicReference<Known> known = new AtomicReference<>();

    @RestClient
    InvoicingClient invoicing;

    public Uni<Boolean> available() {
        var last = known.get();
        if (last != null && last.at().plus(REMEMBERED).isAfter(Instant.now())) {
            return Uni.createFrom().item(last.available());
        }
        return invoicing.availability()
                .map(InvoicingClient.Availability::available)
                .onFailure().recoverWithItem(false)
                .invoke(available -> known.set(new Known(available, Instant.now())));
    }

    /** Forgets what is known, for tests. */
    void forget() {
        known.set(null);
    }
}
