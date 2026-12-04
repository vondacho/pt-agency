package ch.obya.pta.invoicing.infrastructure.external;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.invoicing.application.PaymentGateway;
import ch.obya.pta.invoicing.application.PaymentGateway.Outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Stripe's webhook signature scheme and the reading of checkout events. The secret is a dummy. */
class StripeSignatureTest {

    static final String SECRET = "whsec_unit_dummy";
    StripeGateway gateway;

    @BeforeEach
    void gateway() {
        gateway = new StripeGateway();
        gateway.webhookSecret = Optional.of(SECRET);
        gateway.json = new ObjectMapper();
    }

    static String header(String secret, long timestamp, String payload) {
        return "t=%d,v1=%s".formatted(timestamp, StripeGateway.sign(secret, timestamp + "." + payload));
    }

    private static String reason(Throwable e) {
        return ((Problem.Exception) e).getMessage();
    }

    @Test
    void a_signature_made_with_the_secret_is_accepted_among_others() {
        var now = Instant.now();
        var payload = "{\"id\":\"evt_1\"}";
        var header = "t=%d,v1=%s,v1=%s,v0=old".formatted(now.getEpochSecond(), "deadbeef",
                StripeGateway.sign(SECRET, now.getEpochSecond() + "." + payload));
        gateway.verify(payload, header, now);
    }

    @Test
    void forged_tampered_or_replayed_notifications_are_refused() {
        var now = Instant.now();
        var payload = "{\"id\":\"evt_1\"}";
        assertThatThrownBy(() -> gateway.verify(payload, header("whsec_other", now.getEpochSecond(), payload), now))
                .satisfies(e -> assertThat(reason(e)).contains("does not match"));
        assertThatThrownBy(() -> gateway.verify(payload + " ", header(SECRET, now.getEpochSecond(), payload), now))
                .satisfies(e -> assertThat(reason(e)).contains("does not match"));
        assertThatThrownBy(() -> gateway.verify(payload, header(SECRET, now.getEpochSecond() - 301, payload), now))
                .satisfies(e -> assertThat(reason(e)).contains("tolerance"));
        assertThatThrownBy(() -> gateway.verify(payload, null, now))
                .satisfies(e -> assertThat(reason(e)).contains("missing"));
        assertThatThrownBy(() -> gateway.verify(payload, "t=abc,v1=00", now))
                .satisfies(e -> assertThat(reason(e)).contains("timestamp invalid"));
        assertThatThrownBy(() -> gateway.verify(payload, "v1=00", now))
                .satisfies(e -> assertThat(reason(e)).contains("malformed"));
    }

    @Test
    void without_a_signing_secret_nothing_is_accepted() {
        gateway.webhookSecret = Optional.empty();
        var now = Instant.now();
        assertThatThrownBy(() -> gateway.verify("{}", header(SECRET, now.getEpochSecond(), "{}"), now))
                .satisfies(e -> assertThat(reason(e)).contains("no signing secret"));
    }

    @Test
    void checkout_events_are_read_into_outcomes() {
        var now = Instant.now().getEpochSecond();
        var completed = """
                {"id":"evt_2","type":"checkout.session.completed","data":{"object":{"id":"cs_2","client_reference_id":"o-2","payment_status":"paid"}}}""";
        var notification = (PaymentGateway.Notification) gateway.parse(completed, header(SECRET, now, completed));
        assertThat(notification.session()).isEqualTo("cs_2");
        assertThat(notification.order()).isEqualTo("o-2");
        assertThat(notification.outcome()).isEqualTo(Outcome.PAID);

        // completed but paid later (e.g. bank transfer): not settled yet
        var pending = completed.replace("\"paid\"", "\"unpaid\"");
        assertThat(gateway.parse(pending, header(SECRET, now, pending))).isNull();

        var expired = completed.replace("checkout.session.completed", "checkout.session.expired");
        assertThat(((PaymentGateway.Notification) gateway.parse(expired, header(SECRET, now, expired))).outcome()).isEqualTo(Outcome.EXPIRED);
        var other = "{\"id\":\"evt_3\",\"type\":\"customer.created\",\"data\":{\"object\":{}}}";
        assertThat(gateway.parse(other, header(SECRET, now, other))).isNull();
    }

    @Test
    void a_session_is_paid_once_complete_and_paid() {
        assertThat(StripeGateway.outcome("complete", "paid")).isEqualTo(Outcome.PAID);
        assertThat(StripeGateway.outcome("complete", "unpaid")).isEqualTo(Outcome.OPEN);
        assertThat(StripeGateway.outcome("open", "unpaid")).isEqualTo(Outcome.OPEN);
        assertThat(StripeGateway.outcome("expired", "unpaid")).isEqualTo(Outcome.EXPIRED);
    }

    @Test
    void connect_events_are_signed_with_the_connect_secret_and_tell_an_account_s_state() {
        gateway.connectWebhookSecret = Optional.of("whsec_connect_dummy");
        var now = Instant.now().getEpochSecond();
        var updated = """
                {"id":"evt_9","type":"account.updated","account":"acct_1Luisa","data":{"object":{"id":"acct_1Luisa",
                 "charges_enabled":true,"details_submitted":true,"payouts_enabled":false}}}""";
        var event = gateway.parse(updated, header("whsec_connect_dummy", now, updated));
        assertThat(event).isEqualTo(new PaymentGateway.AccountUpdated("evt_9",
                new PaymentGateway.AccountState("acct_1Luisa", true, true, false)));
        // the platform's endpoint secret still holds
        assertThat(gateway.parse(updated, header(SECRET, now, updated))).isInstanceOf(PaymentGateway.AccountUpdated.class);
    }
}
