package ch.obya.pta.invoicing.domain;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.obya.pta.common.domain.util.Problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {

    private static Order order() {
        return Order.open(UUID.randomUUID(), UUID.randomUUID(), "Monthly group pass", 13900, "chf", LocalDate.now());
    }

    private static String code(Throwable e) {
        return ((Problem.Exception) e).code();
    }

    @Test
    void an_order_is_paid_then_activated_and_notifications_may_repeat() {
        var order = order();
        order.checkout("cs_1", "https://checkout");
        assertThat(order.status()).isEqualTo(Order.Status.PENDING);

        assertThat(order.paid()).isTrue();
        assertThat(order.paid()).isFalse(); // notified again
        assertThat(order.awaitsActivation()).isTrue();
        order.activated();
        order.activated();
        assertThat(order.status()).isEqualTo(Order.Status.ACTIVATED);
        assertThat(order.paidAt()).isNotNull();
        assertThat(order.activatedAt()).isNotNull();
        assertThat(order.paid()).isFalse();
        order.expired(); // a late expiry does not undo a payment
        assertThat(order.status()).isEqualTo(Order.Status.ACTIVATED);
    }

    @Test
    void an_abandoned_or_refused_checkout_cannot_be_paid_anymore() {
        var expired = order();
        expired.expired();
        assertThat(expired.status()).isEqualTo(Order.Status.EXPIRED);
        assertThatThrownBy(expired::paid).satisfies(e -> assertThat(code(e)).isEqualTo("IllegalTransition"));

        var failed = order();
        failed.failed();
        assertThat(failed.status()).isEqualTo(Order.Status.FAILED);
    }

    @Test
    void a_transient_activation_failure_is_retried_a_refusal_is_refunded() {
        var order = order();
        order.paid();
        order.activationFailed("pta-customer unavailable", true);
        assertThat(order.awaitsActivation()).isTrue();
        assertThat(order.attempts()).isEqualTo(1);
        assertThat(order.lastError()).isEqualTo("pta-customer unavailable");

        order.activationFailed("overlapping subscription", false);
        assertThat(order.awaitsActivation()).isFalse();
        assertThat(order.status()).isEqualTo(Order.Status.PAID);
        assertThat(order.awaitsRefund()).isTrue();
        assertThat(order.lastError()).isEqualTo("overlapping subscription");
        assertThat(order.activationDue(java.time.Instant.now())).isTrue();

        for (int i = 0; i < Order.MAX_ATTEMPTS; i++) order.refundFailed();
        assertThat(order.activationDue(java.time.Instant.now().plusSeconds(60))).isFalse();
        assertThat(order.activationDue(java.time.Instant.now().plusSeconds(61 * 60))).isTrue();
        assertThat(order.lastError()).isEqualTo("overlapping subscription"); // why, not what failed since
        order.refunded();
        assertThat(order.awaitsRefund()).isFalse();
        assertThat(order.paid()).isFalse(); // told late that it was paid
        assertThat(order.status()).isEqualTo(Order.Status.REFUNDED);
    }

    @Test
    void an_order_set_aside_is_neither_tried_nor_refunded() {
        var given = order();
        given.paid();
        given.waiting(false, true);
        assertThat(given.awaitsActivation()).isFalse();
        assertThat(given.awaitsRefund()).isFalse();
        assertThat(given.activationDue(java.time.Instant.now().plusSeconds(1_000_000))).isFalse();
    }

    @Test
    void only_a_paid_order_can_be_activated_and_amounts_are_positive() {
        assertThatThrownBy(() -> order().activated()).satisfies(e -> assertThat(code(e)).isEqualTo("IllegalTransition"));
        assertThatThrownBy(() -> Order.open(UUID.randomUUID(), UUID.randomUUID(), "Free", 0, "chf", LocalDate.now()))
                .satisfies(e -> assertThat(code(e)).isEqualTo("AmountInvalid"));
    }

    @Test
    void a_product_is_collected_once_paid() {
        var order = order().product(true, null);
        assertThatThrownBy(order::handedOver).satisfies(e -> assertThat(code(e)).isEqualTo("NothingToCollect"));
        order.paid();
        order.activated();
        assertThat(order.toCollect()).isTrue();
        order.handedOver();
        var at = order.handedOverAt();
        order.handedOver();
        assertThat(order.toCollect()).isFalse();
        assertThat(order.handedOverAt()).isNotNull().isEqualTo(at);

        var pass = order();
        pass.paid();
        pass.activated();
        assertThat(pass.toCollect()).isFalse();
        assertThatThrownBy(pass::handedOver).satisfies(e -> assertThat(code(e)).isEqualTo("NothingToCollect"));
    }

    @Test
    void a_paid_order_is_never_given_up_but_tried_less_often() {
        var now = java.time.Instant.now();
        var order = order();
        order.paid();
        for (int i = 0; i < Order.MAX_ATTEMPTS - 1; i++) order.activationFailed("no mail server", true);
        assertThat(order.activationDue(now)).isTrue();
        order.activationFailed("no mail server", true);
        assertThat(order.awaitsActivation()).isTrue();
        assertThat(order.activationDue(now.plusSeconds(60))).isFalse();
        assertThat(order.activationDue(now.plusSeconds(130))).isTrue();
        for (int i = 0; i < 100; i++) order.activationFailed("no mail server", true);
        assertThat(order.activationDue(now.plusSeconds(59 * 60))).isFalse();
        assertThat(order.activationDue(now.plusSeconds(61 * 60))).isTrue();
    }

    @Test
    void who_pays_for_a_gift_stands_as_their_account() {
        assertThat(Order.accountAsCustomer("42")).isEqualTo(Order.accountAsCustomer("42"))
                .isNotEqualTo(Order.accountAsCustomer("43")).isNotEqualTo(Order.businessAsCustomer("42"));
    }

    @Test
    void cancelled_in_time_it_is_to_be_refunded_until_it_is() {
        var order = Order.forAppointment(UUID.randomUUID(), UUID.randomUUID(), "Personal training", 7000, "CHF", LocalDate.now(),
                UUID.randomUUID(), "GYM");
        assertThatThrownBy(() -> order.cancelled("cancelled")).isInstanceOf(ch.obya.pta.common.domain.util.Problem.Exception.class);
        order.paid();
        order.activated();
        assertThat(order.awaitsRefund()).isFalse();

        order.cancelled("cancelled");
        assertThat(order.awaitsRefund()).isTrue();
        assertThat(order.awaitsActivation()).isFalse();
        order.refundFailed();
        order.cancelled("announced again");
        assertThat(order.attempts()).isEqualTo(1);
        assertThat(order.lastError()).isEqualTo("cancelled");

        order.refunded();
        order.cancelled("announced again");
        assertThat(order.status()).isEqualTo(Order.Status.REFUNDED);
    }

    @Test
    void one_left_to_the_agency_is_refunded_too_once_cancelled() {
        var order = Order.forAppointment(UUID.randomUUID(), UUID.randomUUID(), "Personal training", 7000, "CHF", LocalDate.now(),
                UUID.randomUUID(), "GYM");
        order.paid();
        order.waiting(false, true);

        order.cancelled("cancelled");

        assertThat(order.awaitsRefund()).isTrue();
    }
}
