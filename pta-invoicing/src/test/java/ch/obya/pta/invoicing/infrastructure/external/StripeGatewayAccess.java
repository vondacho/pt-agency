package ch.obya.pta.invoicing.infrastructure.external;

/** Signs test notifications like Stripe does. */
public final class StripeGatewayAccess {

    private StripeGatewayAccess() {
    }

    public static String sign(String secret, String signedPayload) {
        return StripeGateway.sign(secret, signedPayload);
    }
}
