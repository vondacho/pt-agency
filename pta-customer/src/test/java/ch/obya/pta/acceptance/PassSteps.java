package ch.obya.pta.acceptance;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** Clients' passes: bought, given, spent and given back. */
public class PassSteps {

    @Inject
    World world;

    private static LocalDate today() {
        return LocalDate.now();
    }

    // --- what they hold

    @Given("^(Alice|Bob) has a pass with 10 sessions$")
    public void has_a_pass(String name) {
        world.meet(name, today().minusDays(10), today().plusDays(355), 10);
    }

    @Given("^(Alice|Bob) has (\\d+) sessions left on (?:her|his) pass$")
    public void has_sessions_left(String name, int left) {
        world.meet(name, today().minusDays(90), today().plusDays(275), left);
    }

    @Given("^(Alice|Bob) has no session left on (?:her|his) pass, valid until next year$")
    public void has_used_them_all(String name) {
        has_sessions_left(name, 1);
        world.send(world.booked()).join();
        assertThat(world.passSpokenOf().get("credits")).isEqualTo(0);
    }

    @Given("^Alice has booked a class with a pass that (?:ends in (\\d+) days|ended yesterday)$")
    public void has_booked_with_a_pass_ending(Integer days) {
        var to = today().plusDays(days == null ? -1 : days);
        world.meet("Alice", to.minusDays(364), to, 5);
        world.send(world.booked()).join();
    }

    @Given("Carol has never bought anything here")
    public void has_never_bought() {
        world.meet("Carol");
    }

    @Given("Alice's only pass ended last year")
    public void her_only_pass_ended() {
        world.meet("Alice", today().minusDays(800), today().minusDays(436), 2);
    }

    @Given("^(Alice|Bob) is a client$")
    public void is_a_client(String name) {
        has_a_pass(name);
    }

    @Given("Carol has been a client since last year")
    public void has_been_a_client() {
        world.meet("Carol", today().minusDays(200), today().plusDays(165), 3);
    }

    @Given("Bob has a subscription until 30 June")
    public void has_a_subscription_until_june() {
        world.meet("Bob", World.MONTHLY, june().isAfter(today().plusDays(30)) ? today() : june().minusDays(30), june());
    }

    @Given("Alice has a yearly subscription")
    public void has_a_yearly_subscription() {
        world.meet("Alice", World.YEARLY, today().minusDays(100), today().plusDays(265));
    }

    /** The next 30 June, today included. */
    private static LocalDate june() {
        var june = LocalDate.of(today().getYear(), 6, 30);
        return june.isBefore(today()) ? june.plusYears(1) : june;
    }

    // --- bookings, as pta-booking announces them

    @When("her booking for Monday's class is confirmed")
    public void is_booked() {
        world.send(world.booked()).join();
    }

    @When("the same booking is announced again")
    public void is_announced_again() {
        world.send(world.booking()).join();
    }

    @When("^she cancels it$|^she cancels a session paid with the former one$")
    public void cancels() {
        world.send(world.cancelled()).join();
    }

    @When("the business cancels the class")
    public void the_business_cancels() {
        world.send(world.cancelled().put("byBusiness", true)).join();
    }

    @When("the cancellation of her booking arrives before the booking itself")
    public void arrives_in_the_wrong_order() {
        var booking = world.booked();
        world.send(world.cancelled()).join();
        world.send(booking).join();
    }

    @When("she books the same class again")
    public void books_again() {
        world.send(world.booked()).join();
    }

    // --- purchases

    @When("she wants to buy the same pass, starting today")
    public void wants_the_same() {
        world.answered(world.wantsToBuy(World.CARD));
    }

    @When("she buys the same pass again")
    public void buys_the_same() {
        world.wantsToBuy(World.CARD).then().statusCode(200).body("possible", equalTo(true));
        world.pay(World.CARD, null, order()).then().statusCode(200);
    }

    @Given("she has bought the next one, from the day after")
    public void has_bought_the_next() {
        world.pay(World.CARD, today().plusDays(3), order()).then().statusCode(200);
    }

    @When("Bob's payment for a pass is announced twice")
    public void is_paid_twice() {
        world.meet("Bob");
        var order = order();
        world.pay(World.CARD, null, order).then().statusCode(200);
        world.pay(World.CARD, null, order).then().statusCode(200);
    }

    @When("Bob's payments for three different passes arrive together")
    public void are_paid_together() {
        world.meet("Bob");
        var client = world.client();
        // the scenario's own threads only: the world is this one's
        var payments = List.of(World.CARD, World.PERSONAL_TRAINING_CARD, World.MONTHLY).stream()
                .map(article -> paying(client, article)).toList();
        payments.forEach(p -> assertThat(p.join()).isEqualTo(200));
    }

    @When("^she buys a subscription while (\\d+) bookings are taken from her pass$")
    public void buys_while_booking(int bookings) {
        var paid = paying(world.client(), World.MONTHLY);
        for (int i = 0; i < bookings; i++) {
            world.anotherClass();
            world.send(world.booked()).join();
        }
        assertThat(paid.join()).isEqualTo(200);
    }

    private static CompletableFuture<Integer> paying(String client, String article) {
        return CompletableFuture.supplyAsync(() -> ch.obya.pta.customer.Tenancy.as(ch.obya.pta.customer.Tenancy.FRANCOIS)
                .contentType("application/json").body(Map.of("articleId", article))
                .put("/customers/{id}/purchases/{order}", client, order()).statusCode());
    }

    private static String order() {
        return UUID.randomUUID().toString();
    }

    // --- given by the business

    @When("the owner gives her a free pass for one class")
    public void is_given_a_free_pass() {
        world.business().body(Map.of("articleId", World.BOOTCAMP)).post("/customers/{id}/free-passes", world.client())
                .then().statusCode(201);
    }

    @When("^he uses a gift of the same (pass|subscription)$")
    public void uses_a_gift(String kind) {
        world.business().body(Map.of("address", world.address("a gift"), "language", "en",
                "article", kind.equals("pass") ? World.CARD : World.MONTHLY,
                "giver", Map.of("kind", "OWNER", "id", "account-1", "name", "François"))).post("/gifts").then().statusCode(201);
        world.business().body(Map.of("token", world.link("a gift", "gift"), "customer", world.client()))
                .post("/gifts/acceptance").then().statusCode(200);
    }

    @When("^the owner gives (Bob) a free pass for the Bootcamp class$")
    public void gives_a_free_pass(String name) {
        world.answered(world.business().body(Map.of("articleId", World.BOOTCAMP)).post("/customers/{id}/free-passes", world.speakOf(name)),
                "FreePassAlreadyHeld");
    }

    // --- what they have then

    @Then("^(Bob|Carol) has one free Bootcamp class, valid one month$")
    public void has_one_free_class(String name) {
        world.speakOf(name);
        assertThat(world.subscriptions()).filteredOn(s -> Boolean.TRUE.equals(s.get("offered"))).singleElement().satisfies(free -> {
            assertThat(((Map<?, ?>) free.get("articleId")).get("id")).isEqualTo(World.BOOTCAMP);
            assertThat(free).containsEntry("credits", 1);
            assertThat(World.day(free, "from")).isEqualTo(today());
            assertThat(World.day(free, "to")).isEqualTo(today().plusMonths(1).minusDays(1));
        });
    }

    @Then("^she has (\\d+) sessions left$")
    public void has_left(int sessions) {
        assertThat(world.passSpokenOf()).containsEntry("credits", sessions);
    }

    @Then("^s?he has 10 sessions to use from today$")
    public void has_ten_from_today() {
        assertThat(others()).singleElement().satisfies(next -> {
            assertThat(next).containsEntry("credits", 10);
            assertThat(World.day(next, "from")).isEqualTo(today());
        });
    }

    @Then("she has 1 session left on the former one, until its own last day")
    public void has_one_left_on_the_former() {
        assertThat(world.passSpokenOf()).containsEntry("credits", 1);
        assertThat(World.day(world.passSpokenOf(), "to")).isEqualTo(today().plusDays(275));
    }

    @Then("^she has her session back, to use within (\\d+) days$")
    public void has_it_back(int days) {
        assertThat(world.passSpokenOf()).containsEntry("credits", 5);
        assertThat(World.day(world.passSpokenOf(), "to")).isEqualTo(today().plusDays(days));
    }

    @Then("she still has the next one")
    public void still_has_the_next() {
        assertThat(others()).singleElement().satisfies(next -> {
            assertThat(next).containsEntry("credits", 10);
            assertThat(World.day(next, "from")).isEqualTo(today().plusDays(3));
        });
    }

    @Then("the gift starts on 1 July")
    public void starts_in_july() {
        assertThat(others()).singleElement().satisfies(gift -> assertThat(World.day(gift, "from")).isEqualTo(june().plusDays(1)));
    }

    @Then("the gift starts the day after his pass ends")
    public void follows_the_pass() {
        assertThat(others()).singleElement()
                .satisfies(gift -> assertThat(World.day(gift, "from")).isEqualTo(World.day(world.passSpokenOf(), "to").plusDays(1)));
    }

    @Then("she is told until when she holds hers")
    public void is_told_until_when() {
        world.answer().then().statusCode(200).body("heldUntil", equalTo(World.day(world.passSpokenOf(), "to").toString()));
    }

    @Then("it can't be bought")
    public void cannot_be_bought() {
        world.answer().then().body("possible", equalTo(false));
        assertThat(others()).isEmpty();
    }

    @Then("he has one pass")
    public void has_one() {
        assertThat(articles()).containsExactly(World.CARD);
    }

    @Then("he has all three passes")
    public void has_all_three() {
        assertThat(articles()).containsExactlyInAnyOrder(World.CARD, World.PERSONAL_TRAINING_CARD, World.MONTHLY);
    }

    @Then("she has the subscription")
    public void has_the_subscription() {
        assertThat(articles()).contains(World.MONTHLY);
    }

    @Then("^she may (not )?buy the trial$")
    public void may_try(String not) {
        world.wantsToBuy(World.TRIAL).then().statusCode(200).body("possible", equalTo(not == null));
    }

    /** What they hold but the pass spoken of. */
    private List<Map<String, Object>> others() {
        return world.subscriptions().stream().filter(s -> !((Map<?, ?>) s.get("id")).get("id").equals(world.pass())).toList();
    }

    private List<String> articles() {
        return world.subscriptions().stream().map(s -> (String) ((Map<?, ?>) s.get("articleId")).get("id")).toList();
    }
}
