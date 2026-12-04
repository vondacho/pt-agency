package ch.obya.pta.invoicing.infrastructure.web;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.PaymentAccounts;

/** The business's own Stripe account (Stripe Connect): how it is paid, and its onboarding. */
@Path("/payments/account")
@Produces(MediaType.APPLICATION_JSON)
public class PaymentAccountResource {

    /**
     * @param email     the business's e-mail, pre-filled at Stripe
     * @param country   the business's country (ISO 3166 alpha-2), e.g. CH or PT; Stripe's default when absent
     * @param returnUrl where Stripe sends the business back after the onboarding
     * @param refreshUrl where Stripe sends it when the link has expired (to ask for a new one)
     */
    public record Onboarding(String email, String country, String returnUrl, String refreshUrl) {
    }

    public record Link(String url) {
    }

    @Inject
    PaymentAccounts accounts;

    /** How the business is paid: CONNECTED (its account), OWN_ACCOUNT (the platform key's own) or NONE yet. */
    @GET
    public Uni<PaymentAccounts.Status> status() {
        return accounts.status();
    }

    /** A one-time link to Stripe's onboarding of the business's account, created if none. */
    @POST
    @Path("/onboarding")
    @Consumes(MediaType.APPLICATION_JSON)
    public Uni<Link> onboarding(Onboarding input) {
        if (input == null || isBlank(input.returnUrl()) || isBlank(input.refreshUrl())) {
            throw new BadRequestException("returnUrl and refreshUrl are required");
        }
        if (input.country() != null && !input.country().isBlank() && !input.country().matches("[A-Za-z]{2}")) {
            throw new BadRequestException("country must be an ISO 3166 alpha-2 code");
        }
        return accounts.onboarding(input.email(), input.country(), input.returnUrl(), input.refreshUrl()).map(Link::new);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
