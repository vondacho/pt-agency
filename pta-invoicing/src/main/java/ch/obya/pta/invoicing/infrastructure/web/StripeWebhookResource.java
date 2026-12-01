package ch.obya.pta.invoicing.infrastructure.web;

import java.util.Map;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.CheckoutService;

/**
 * Stripe's notifications about checkouts. The raw body is needed to verify the signature.
 * Answers 2xx once handled; on failure Stripe sends the notification again.
 */
@Path("/webhooks/stripe")
public class StripeWebhookResource {

    @Inject
    CheckoutService service;

    @POST
    @Consumes("application/json")
    @Produces({"application/json", "application/problem+json"})
    public Uni<Map<String, Boolean>> receive(String payload, @HeaderParam("Stripe-Signature") String signature) {
        return Uni.createFrom().deferred(() -> service.onNotification(payload, signature))
                .replaceWith(Map.of("received", true));
    }
}
