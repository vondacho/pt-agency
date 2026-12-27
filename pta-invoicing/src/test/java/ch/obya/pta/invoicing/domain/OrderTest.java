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
    void a_transient_activation_failure_is_retried_a_refusal_is_not() {
        var order = order();
        order.paid();
        order.activationFailed("pta-customer unavailable", true);
        assertThat(order.awaitsActivation()).isTrue();
        assertThat(order.attempts()).isEqualTo(1);
        assertThat(order.lastError()).isEqualTo("pta-customer unavailable");

        order.activationFailed("overlapping subscription", false);
        assertThat(order.awaitsActivation()).isFalse();
        assertThat(order.status()).isEqualTo(Order.Status.PAID);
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
}
