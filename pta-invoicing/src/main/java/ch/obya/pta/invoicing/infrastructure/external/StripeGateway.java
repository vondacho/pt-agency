package ch.obya.pta.invoicing.infrastructure.external;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.PaymentGateway;
import ch.obya.pta.invoicing.domain.InvoicingProblem;
import ch.obya.pta.invoicing.domain.Order;

/**
 * Stripe Checkout, through Stripe's REST API: the customer pays on Stripe's hosted page, so no card data reaches
 * the agency. With Stripe Connect, a business's payments are direct charges on its connected account (header
 * {@code Stripe-Account}), the platform's fee taken as an application fee; an order without connected account is
 * charged on the platform key's own account. Notifications (webhooks) are verified with the endpoint's signing secret, as Stripe documents it:
 * an HMAC-SHA256 of {@code timestamp.payload}, with a tolerance on the timestamp against replays.
 */
@ApplicationScoped
public class StripeGateway implements PaymentGateway {

    /** Notifications older than this are refused (replays). */
    static final long TOLERANCE_SECONDS = 300;

    public record Session(String id, String url, String status,
                          @JsonProperty("payment_status") String paymentStatus,
                          @JsonProperty("client_reference_id") String clientReferenceId,
                          @JsonProperty("payment_intent") String paymentIntent) {
    }

    public record Refund(String id, String status) {
    }

    @Path("/v1/refunds")
    @RegisterRestClient(configKey = "stripe")
    public interface StripeRefunds {
        @POST
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        Uni<Refund> create(@HeaderParam("Authorization") String authorization,
                           @HeaderParam("Idempotency-Key") String idempotencyKey,
                           @HeaderParam(ACCOUNT_HEADER) String account, String form);
    }

    /** The header naming the connected account a call acts on; absent: the platform's own account. */
    static final String ACCOUNT_HEADER = "Stripe-Account";

    public record Account(String id, @JsonProperty("charges_enabled") boolean chargesEnabled,
                          @JsonProperty("details_submitted") boolean detailsSubmitted,
                          @JsonProperty("payouts_enabled") boolean payoutsEnabled) {
    }

    public record AccountLink(String url) {
    }

    @Path("/v1")
    @RegisterRestClient(configKey = "stripe")
    public interface StripeConnect {
        @POST
        @Path("/accounts")
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        Uni<Account> create(@HeaderParam("Authorization") String authorization,
                            @HeaderParam("Idempotency-Key") String idempotencyKey, String form);

        @GET
        @Path("/accounts/{id}")
        Uni<Account> get(@HeaderParam("Authorization") String authorization, @RestPath String id);

        @POST
        @Path("/account_links")
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        Uni<AccountLink> link(@HeaderParam("Authorization") String authorization, String form);
    }

    @RestClient
    StripeConnect connect;

    @RestClient
    StripeRefunds refunds;

    @Path("/v1/checkout/sessions")
    @RegisterRestClient(configKey = "stripe")
    public interface StripeApi {
        @POST
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        Uni<Session> create(@HeaderParam("Authorization") String authorization,
                            @HeaderParam("Idempotency-Key") String idempotencyKey,
                            @HeaderParam(ACCOUNT_HEADER) String account, String form);

        @GET
        @Path("/{id}")
        Uni<Session> get(@HeaderParam("Authorization") String authorization, @HeaderParam(ACCOUNT_HEADER) String account,
                         @RestPath String id);
    }

    @RestClient
    StripeApi api;

    @Inject
    ObjectMapper json;

    @ConfigProperty(name = "pta.stripe.secret-key")
    java.util.Optional<String> secretKey;

    @ConfigProperty(name = "pta.stripe.webhook-secret")
    java.util.Optional<String> webhookSecret;

    /** The signing secret of the platform's Connect endpoint (events of the connected accounts). */
    @ConfigProperty(name = "pta.stripe.connect-webhook-secret")
    java.util.Optional<String> connectWebhookSecret = java.util.Optional.empty();

    @Override
    public boolean available() {
        return secretKey.filter(k -> !k.isBlank()).isPresent();
    }

    private String authorization() {
        return "Bearer " + secretKey.orElseThrow(InvoicingProblem.PaymentUnavailable.toException());
    }

    @Override
    public Uni<Checkout> createCheckout(Order order, String email, String language, String description, String successUrl,
                                        String cancelUrl, Instant expiresAt) {
        if (!available()) {
            return Uni.createFrom().failure(InvoicingProblem.PaymentUnavailable.toException().get());
        }
        var form = new LinkedHashMap<String, String>();
        form.put("mode", "payment");
        form.put("client_reference_id", order.id().toString());
        form.put("metadata[order]", order.id().toString());
        form.put("success_url", successUrl);
        form.put("cancel_url", cancelUrl);
        form.put("expires_at", String.valueOf(expiresAt.getEpochSecond()));
        form.put("line_items[0][quantity]", "1");
        form.put("line_items[0][price_data][currency]", order.currency());
        form.put("line_items[0][price_data][unit_amount]", String.valueOf(order.amount()));
        form.put("line_items[0][price_data][product_data][name]", order.articleName());
        form.put("line_items[0][price_data][product_data][description]", description);
        // the checkout's language; without it, Stripe's guess from the browser
        if (language != null) form.put("locale", language);
        // no payment_method_types: the methods are those enabled in the Stripe Dashboard (cards, MB WAY, Multibanco...)
        if (email != null && !email.isBlank()) {
            form.put("customer_email", email);
        }
        if (order.merchantAccount() != null && order.applicationFee() > 0) {
            form.put("payment_intent_data[application_fee_amount]", String.valueOf(order.applicationFee()));
        }
        // the order's id: a retried creation returns the same session instead of a second one
        return api.create(authorization(), "checkout-" + order.id(), order.merchantAccount(), encode(form))
                .map(s -> new Checkout(s.id(), s.url()))
                .onFailure().transform(f -> InvoicingProblem.ServiceUnavailable.toException("Stripe", f.getMessage()).get());
    }

    @Override
    public Uni<Void> refund(Order order) {
        if (order.checkoutSession() == null) return Uni.createFrom().voidItem();
        var account = order.merchantAccount();
        // a direct charge is refunded by its account; the platform gives its fee back too
        return api.get(authorization(), account, order.checkoutSession())
                .flatMap(s -> s.paymentIntent() == null
                        ? Uni.createFrom().failure(InvoicingProblem.ServiceUnavailable.toException("Stripe", "no payment to refund").get())
                        : refunds.create(authorization(), refundKey(order), account, encode(account != null && order.applicationFee() > 0
                                ? Map.of("payment_intent", s.paymentIntent(), "refund_application_fee", "true")
                                : Map.of("payment_intent", s.paymentIntent())))
                        .replaceWithVoid()
                        .onFailure(StripeGateway::refundedAlready).recoverWithNull())
                .onFailure().transform(f -> f instanceof ch.obya.pta.common.domain.util.Problem.Exception ? f
                        : InvoicingProblem.ServiceUnavailable.toException("Stripe", f.getMessage()).get());
    }

    /**
     * Another key for each new try: Stripe answers a key it knows as it did the first time, even with an error, for a
     * day. Nothing is given back twice: it refuses to refund more than what was paid ({@link #refundedAlready}).
     */
    private static String refundKey(Order order) {
        return "refund-" + order.id() + (order.awaitsRefund() && order.attempts() > 0 ? "-" + order.attempts() : "");
    }

    /** A former try went through although its answer was lost, or the business refunded it from its Stripe account. */
    private static boolean refundedAlready(Throwable f) {
        if (!(f instanceof WebApplicationException e) || e.getResponse().getStatus() != 400) return false;
        var body = e.getResponse().readEntity(String.class);
        return body != null && body.contains("\"charge_already_refunded\"");
    }

    @Override
    public Uni<Outcome> outcomeOf(String session, String account) {
        return api.get(authorization(), account, session)
                .map(s -> outcome(s.status(), s.paymentStatus()))
                .onFailure().transform(f -> InvoicingProblem.ServiceUnavailable.toException("Stripe", f.getMessage()).get());
    }

    static Outcome outcome(String status, String paymentStatus) {
        if ("expired".equals(status)) return Outcome.EXPIRED;
        if ("complete".equals(status) && ("paid".equals(paymentStatus) || "no_payment_required".equals(paymentStatus))) {
            return Outcome.PAID;
        }
        return Outcome.OPEN; // still open, or completed with a payment on its way (asynchronous methods)
    }

    @Override
    public Uni<String> createAccount(String business, String email, String country) {
        if (!available()) return Uni.createFrom().failure(InvoicingProblem.PaymentUnavailable.toException().get());
        var form = new LinkedHashMap<String, String>();
        form.put("type", "standard");
        form.put("metadata[business]", business);
        if (email != null && !email.isBlank()) form.put("email", email);
        if (country != null && !country.isBlank()) form.put("country", country.toUpperCase(java.util.Locale.ROOT));
        return connect.create(authorization(), "account-" + business, encode(form)).map(Account::id)
                .onFailure().transform(StripeGateway::unavailable);
    }

    @Override
    public Uni<String> onboardingLink(String account, String refreshUrl, String returnUrl) {
        var form = new LinkedHashMap<String, String>();
        form.put("account", account);
        form.put("refresh_url", refreshUrl);
        form.put("return_url", returnUrl);
        form.put("type", "account_onboarding");
        return connect.link(authorization(), encode(form)).map(AccountLink::url)
                .onFailure().transform(StripeGateway::unavailable);
    }

    @Override
    public Uni<AccountState> account(String account) {
        return connect.get(authorization(), account)
                .map(a -> new AccountState(a.id(), a.chargesEnabled(), a.detailsSubmitted(), a.payoutsEnabled()))
                .onFailure().transform(StripeGateway::unavailable);
    }

    private static Throwable unavailable(Throwable f) {
        return f instanceof ch.obya.pta.common.domain.util.Problem.Exception ? f
                : InvoicingProblem.ServiceUnavailable.toException("Stripe", f.getMessage()).get();
    }

    @Override
    public Event parse(String payload, String signature) {
        verify(payload, signature, Instant.now());
        JsonNode event;
        try {
            event = json.readTree(payload);
        } catch (Exception e) {
            throw InvoicingProblem.InvalidNotification.toException("not JSON").get();
        }
        var type = event.path("type").asText();
        if ("account.updated".equals(type)) {
            var a = event.path("data").path("object");
            return new AccountUpdated(event.path("id").asText(), new AccountState(a.path("id").asText(),
                    a.path("charges_enabled").asBoolean(), a.path("details_submitted").asBoolean(),
                    a.path("payouts_enabled").asBoolean()));
        }
        var session = event.path("data").path("object");
        var outcome = switch (type) {
            case "checkout.session.completed" -> outcome("complete", session.path("payment_status").asText());
            case "checkout.session.async_payment_succeeded" -> Outcome.PAID;
            case "checkout.session.async_payment_failed" -> Outcome.FAILED;
            case "checkout.session.expired" -> Outcome.EXPIRED;
            default -> null;
        };
        if (outcome == null || outcome == Outcome.OPEN) {
            return null;
        }
        return new Notification(event.path("id").asText(), session.path("id").asText(),
                session.path("client_reference_id").asText(null), outcome);
    }

    /** Checks the {@code Stripe-Signature} header: {@code t=<timestamp>,v1=<signature>[,v1=...]}. */
    void verify(String payload, String header, Instant now) {
        var secrets = java.util.stream.Stream.of(webhookSecret, connectWebhookSecret)
                .flatMap(java.util.Optional::stream).filter(s -> !s.isBlank()).toList();
        if (secrets.isEmpty()) throw InvoicingProblem.InvalidNotification.toException("no signing secret configured").get();
        if (payload == null || header == null || header.isBlank()) {
            throw InvoicingProblem.InvalidNotification.toException("signature missing").get();
        }
        long timestamp = -1;
        List<String> signatures = new ArrayList<>();
        for (var part : header.split(",")) {
            var kv = part.trim().split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].equals("t")) {
                try {
                    timestamp = Long.parseLong(kv[1]);
                } catch (NumberFormatException e) {
                    throw InvoicingProblem.InvalidNotification.toException("timestamp invalid").get();
                }
            } else if (kv[0].equals("v1")) {
                signatures.add(kv[1]);
            }
        }
        if (timestamp < 0 || signatures.isEmpty()) {
            throw InvoicingProblem.InvalidNotification.toException("signature malformed").get();
        }
        if (Math.abs(now.getEpochSecond() - timestamp) > TOLERANCE_SECONDS) {
            throw InvoicingProblem.InvalidNotification.toException("timestamp outside the tolerance").get();
        }
        var signed = timestamp + "." + payload;
        var matches = secrets.stream().map(secret -> sign(secret, signed)).anyMatch(expected -> signatures.stream()
                .anyMatch(s -> MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), s.getBytes(StandardCharsets.UTF_8))));
        if (!matches) {
            throw InvoicingProblem.InvalidNotification.toException("signature does not match").get();
        }
    }

    static String sign(String secret, String signedPayload) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encode(Map<String, String> form) {
        return form.entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
