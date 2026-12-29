package ch.obya.pta.acceptance;

import jakarta.inject.Inject;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import static org.assertj.core.api.Assertions.assertThat;

/** Going to pay, paying or not, and what becomes of it. */
public class PaymentSteps {

    private static final String GIVES_A_PASS = "PUT /customers/{id}/purchases/{payment}";

    @Inject
    World world;

    @Given("Alice went to pay for a pass")
    public void went_to_pay_for_a_pass() {
        world.goToPay(World.CARD);
    }

    @Given("Alice went to pay for the same pass in two tabs")
    public void went_to_pay_for_the_same_pass_twice() {
        world.goToPay(World.CARD);
        world.goToPay(World.CARD);
    }

    @Given("Alice went to pay for the same video course in two tabs")
    public void went_to_pay_for_the_same_video_course_twice() {
        world.goToPay(World.VIDEO_COURSE);
        world.goToPay(World.VIDEO_COURSE);
    }

    @Given("Alice chose to pay by bank reference")
    public void chose_to_pay_by_bank_reference() {
        world.goToPay(World.CARD);
        world.onStripesPage(world.placed(0), "reference");
        world.stripeTells(world.placed(0), "checkout.session.completed", "unpaid");
    }

    @Given("Bob went to pay for a personal training")
    public void went_to_pay_for_a_personal_training() {
        world.goToPayTheSession();
    }

    @Given("Bob paid for a personal training")
    public void paid_for_a_personal_training() {
        world.goToPayTheSession();
        world.paid(world.placed(0));
        assertThat(world.status(world.placed(0))).isEqualTo("ACTIVATED");
    }

    @Given("someone else got the slot")
    public void someone_else_got_the_slot() {
        world.slotLost();
    }

    @Given("the slot Bob is paying for was taken by someone else")
    public void the_slot_being_paid_was_taken() {
        world.goToPayTheSession();
        world.slotLost();
    }

    @When("her/his/Alice's payment is received")
    public void payment_is_received() {
        if (world.placed().isEmpty()) world.goToPay(World.CARD);
        world.paid(world.placed(0));
    }

    @When("her payment is announced twice")
    public void payment_is_announced_twice() {
        world.paid(world.placed(0));
        world.paid(world.placed(0));
    }

    @When("both payments are received")
    public void both_payments_are_received() {
        world.placed().forEach(world::paid);
    }

    @When("the payment is received 3 days later")
    public void payment_is_received_days_later() {
        world.onStripesPage(world.placed(0), "card");
        world.stripeTells(world.placed(0), "checkout.session.async_payment_succeeded", "paid");
    }

    @When("she comes back to the shop, having paid")
    public void comes_back_having_paid() {
        world.onStripesPage(world.placed(0), "card");
    }

    @When("she/he leaves without paying")
    public void leaves_without_paying() {
        world.onStripesPage(world.placed(0), "nothing");
        world.stripeTells(world.placed(0), "checkout.session.expired", "unpaid");
    }

    @When("its cancellation is announced twice")
    public void cancellation_is_announced_twice() {
        world.cancelled(world.placed(0));
        world.cancelled(world.placed(0));
    }

    @Given("the clients' service does not answer")
    public void the_clients_service_does_not_answer() {
        MicrocksResource.answersTooLate(MicrocksResource.CUSTOMER, GIVES_A_PASS);
    }

    @Given("Alice's pass could not be given {int} times in a row")
    public void the_pass_could_not_be_given(int times) {
        the_clients_service_does_not_answer();
        payment_is_received();
        for (int i = 1; i < times; i++) world.aMinuteLater();
        assertThat(world.status(world.placed(0))).isEqualTo("PAID");
    }

    @When("the clients' service answers again")
    public void the_clients_service_answers_again() {
        MicrocksResource.answersAgain(MicrocksResource.CUSTOMER);
        world.hoursLater();
    }

    @Given("Stripe does not answer when he is to be refunded")
    public void stripe_does_not_answer() {
        MicrocksResource.answersTooLate(MicrocksResource.STRIPE, "POST /v1/refunds");
        world.paid(world.placed(0));
        assertThat(world.status(world.placed(0))).isEqualTo("PAID");
    }

    @Given("Stripe does not answer")
    public void stripe_is_down() {
        MicrocksResource.answersTooLate(MicrocksResource.STRIPE, "POST /v1/refunds");
    }

    @When("its cancellation is announced")
    public void cancellation_is_announced() {
        world.cancelled(world.placed(0));
    }

    @Then("the business reads that his payment is being refunded")
    public void is_being_refunded() {
        // what it pays with stays on the list, and is not given any more
        world.aMinuteLater();
        assertThat(ReceivedSteps.payments(world.shop())).filteredOn(p -> world.placed(0).equals(p.get("id"))).singleElement()
                .satisfies(p -> assertThat(p).containsEntry("refunding", true).containsEntry("status", "PAID"));
    }

    @Then("his payment is refunded, once, when Stripe answers again")
    public void refunded_when_stripe_answers_again() {
        stripe_answers_again();
        world.aMinuteLater();
        refunded(world.placed(0));
    }

    @When("Stripe answers again")
    public void stripe_answers_again() {
        MicrocksResource.answersAgain(MicrocksResource.STRIPE);
        world.hoursLater();
    }

    @After
    public void all_answer_again() {
        MicrocksResource.answersAgain(MicrocksResource.CUSTOMER);
        MicrocksResource.answersAgain(MicrocksResource.STRIPE);
    }

    @Then("she has her pass")
    public void has_the_pass() {
        assertThat(world.placed()).hasSize(1);
        assertThat(world.status(world.placed(0))).isEqualTo("ACTIVATED");
        assertThat(world.refunds(world.placed(0))).isZero();
    }

    @Then("she has one pass")
    public void has_one_pass() {
        assertThat(world.placed().stream().map(world::status).filter("ACTIVATED"::equals)).hasSize(1);
        assertThat(world.refunds(world.placed(0))).isZero();
    }

    @Then("she can open it")
    public void can_open_it() {
        var order = world.order(world.placed(0));
        assertThat(order.getString("status")).isEqualTo("ACTIVATED");
        assertThat(order.getBoolean("digital")).isTrue();
        assertThat(world.refunds(world.placed(0))).isZero();
    }

    @Then("she has no pass, and nothing was charged")
    public void has_no_pass() {
        var order = world.order(world.placed(0));
        assertThat(order.getString("status")).isEqualTo("EXPIRED");
        assertThat(order.getString("paidAt")).isNull();
    }

    @Then("her order waits for the payment")
    public void the_order_waits_for_the_payment() {
        assertThat(world.status(world.placed(0))).isEqualTo("PENDING");
    }

    @Then("her order is paid, and her pass is on its way")
    public void the_pass_is_on_its_way() {
        assertThat(world.status(world.placed(0))).isEqualTo("PAID");
        assertThat(world.refunds(world.placed(0))).isZero();
    }

    @Then("his session is booked")
    public void the_session_is_booked() {
        assertThat(world.status(world.placed(0))).isEqualTo("ACTIVATED");
    }

    @Then("the slot is free again")
    public void the_slot_is_free_again() {
        assertThat(world.status(world.placed(0))).isEqualTo("EXPIRED");
        assertThat(world.bookingTheSlot()).isEqualTo(404);
    }

    @Then("his/her/Alice's payment is refunded")
    public void the_payment_is_refunded() {
        refunded(world.placed(0));
    }

    @Then("his payment is refunded, once")
    public void the_payment_is_refunded_once() {
        refunded(world.placed(0));
    }

    @Then("the second payment is refunded")
    public void the_second_payment_is_refunded() {
        refunded(world.placed(1));
    }

    private void refunded(String order) {
        assertThat(world.status(order)).isEqualTo("REFUNDED");
        assertThat(world.refunds(order)).isEqualTo(1);
    }
}
