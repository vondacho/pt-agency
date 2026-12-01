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
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.PaymentGateway;
import ch.obya.pta.invoicing.domain.InvoicingProblem;
import ch.obya.pta.invoicing.domain.Order;

/**
 * Stripe Checkout, through Stripe's REST API: the customer pays on Stripe's hosted page, so no card data reaches
 * the agency. Notifications (webhooks) are verified with the endpoint's signing secret, as Stripe documents it:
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
                           @HeaderParam("Idempotency-Key") String idempotencyKey, String form);
    }

    @RestClient
    StripeRefunds refunds;

    @Path("/v1/checkout/sessions")
    @RegisterRestClient(configKey = "stripe")
    public interface StripeApi {
        @POST
        @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
        Uni<Session> create(@HeaderParam("Authorization") String authorization,
                            @HeaderParam("Idempotency-Key") String idempotencyKey, String form);

        @GET
        @Path("/{id}")
        Uni<Session> get(@HeaderParam("Authorization") String authorization, @RestPath String id);
    }

    @RestClient
    StripeApi api;

    @Inject
    ObjectMapper json;

    @ConfigProperty(name = "pta.stripe.secret-key")
    java.util.Optional<String> secretKey;

    @ConfigProperty(name = "pta.stripe.webhook-secret")
    java.util.Optional<String> webhookSecret;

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
        // the order's id: a retried creation returns the same session instead of a second one
        return api.create(authorization(), "checkout-" + order.id(), encode(form))
                .map(s -> new Checkout(s.id(), s.url()))
                .onFailure().transform(f -> InvoicingProblem.ServiceUnavailable.toException("Stripe", f.getMessage()).get());
    }

    @Override
    public Uni<Void> refund(Order order) {
        if (order.checkoutSession() == null) return Uni.createFrom().voidItem();
        return api.get(authorization(), order.checkoutSession())
                .flatMap(s -> s.paymentIntent() == null
                        ? Uni.createFrom().failure(InvoicingProblem.ServiceUnavailable.toException("Stripe", "no payment to refund").get())
                        : refunds.create(authorization(), "refund-" + order.id(), encode(Map.of("payment_intent", s.paymentIntent()))))
                .onFailure().transform(f -> f instanceof ch.obya.pta.common.domain.util.Problem.Exception ? f
                        : InvoicingProblem.ServiceUnavailable.toException("Stripe", f.getMessage()).get())
                .replaceWithVoid();
    }

    @Override
    public Uni<Outcome> outcomeOf(String session) {
        return api.get(authorization(), session)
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
    public Notification parse(String payload, String signature) {
        verify(payload, signature, Instant.now());
        JsonNode event;
        try {
            event = json.readTree(payload);
        } catch (Exception e) {
            throw InvoicingProblem.InvalidNotification.toException("not JSON").get();
        }
        var type = event.path("type").asText();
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
        var secret = webhookSecret.filter(s -> !s.isBlank())
                .orElseThrow(InvoicingProblem.InvalidNotification.toException("no signing secret configured"));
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
        var expected = sign(secret, timestamp + "." + payload);
        var matches = signatures.stream().anyMatch(s -> MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), s.getBytes(StandardCharsets.UTF_8)));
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
