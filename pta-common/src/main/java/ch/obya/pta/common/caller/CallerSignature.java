package ch.obya.pta.common.caller;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientRequestFilter;

/**
 * Says to the service called who calls, and proves it: put {@code @RegisterProvider(CallerSignature.class)} on every REST
 * client interface between services. Never a {@code @Provider}: it would go with the calls to others too, Stripe's.
 */
@ApplicationScoped
public class CallerSignature implements ClientRequestFilter {

    @Inject
    Callers callers;

    @Override
    public void filter(ClientRequestContext request) {
        callers.ownKey().ifPresent(key -> {
            request.getHeaders().putSingle(CallerKeys.CALLER, callers.self());
            request.getHeaders().putSingle(CallerKeys.KEY, key);
        });
    }
}
