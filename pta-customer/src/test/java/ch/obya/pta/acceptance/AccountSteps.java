package ch.obya.pta.acceptance;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;

import jakarta.inject.Inject;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.restassured.response.Response;

import ch.obya.pta.customer.application.ClosureService;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.vo.Closure;
import ch.obya.pta.customer.domain.vo.CustomerId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

/**
 * Accounts closed and opened again. pta-booking is played: whoever asks had booked the two sessions its contract tells,
 * one in six hours, too late to cancel, the other in two months.
 */
@ScenarioScope
public class AccountSteps {

    @Inject
    World world;
    @Inject
    PassSteps passes;
    @Inject
    GiftSteps gifts;
    @Inject
    InvitationSteps invitations;
    @Inject
    ClosureService service;
    @Inject
    CustomerRepository customers;
    @Inject
    MockMailbox mailbox;

    private String gift;

    @After("@accounts")
    public void everything_answers() {
        MicrocksResource.planningAnswers();
        ClosureMailServer.refuses = false;
    }

    // --- before

    @Given("she has 6 sessions left on a pass, and two sessions booked")
    public void has_a_pass_too() {
        world.speakOf("Alice");
        world.pay(World.CARD, null, UUID.randomUUID().toString()).then().statusCode(200);
        for (var i = 0; i < 4; i++) {
            world.anotherClass();
            world.speakOfPass((String) ((Map<?, ?>) world.subscriptions().getFirst().get("id")).get("id"));
            world.send(world.booked()).join();
        }
        passes.has_left(6);
    }

    @Given("pta-booking does not answer")
    public void no_planning() {
        MicrocksResource.planningOutOfOrder();
    }

    @Given("pta-booking keeps everyone waiting")
    public void slow_planning() {
        MicrocksResource.planningOutOfOrder(9000);
    }

    @Given("no e-mail can be sent")
    public void no_mail() {
        ClosureMailServer.refuses = true;
    }

    @Given("her account is closed")
    public void is_closed_already() {
        closes();
        world.answer().then().statusCode(200);
    }

    @Given("the owner closed her account")
    public void owner_closed() {
        the_owner_closes();
        world.answer().then().statusCode(200);
    }

    @Given("Alice asked for a monthly pass")
    public void asked_for_a_pass() {
        world.speakOf("Alice");
        world.business().body(Map.of("articleId", World.MONTHLY)).post("/customers/{id}/subscription-requests", world.client()).then().statusCode(201);
        world.business().get("/customers/{id}/subscription-requests", world.client()).then().statusCode(200).body("", hasSize(1));
    }

    @Given("Alice offered Carol a pass, and paid it")
    public void offered_and_paid() {
        gifts.offers("Alice", "pass");
        gifts.is_paid();
        gift = world.link("Carol", "gift");
        world.speakOf("Alice");
    }

    @Given("^she uses the site in (English|German)$")
    public void uses(String language) {
        world.business().body(Map.of("language", language.equals("German") ? "de" : "en")).put("/customers/{id}/language", world.client())
                .then().statusCode(204);
    }

    // --- closing, opening again

    @When("she wants to close her account")
    public void wants_to_close() {
        timed(() -> world.answered(world.business().get("/customers/{id}/closure", world.client())));
        world.answer().then().statusCode(200);
    }

    @When("she closes her account")
    public void closes() {
        close("CLIENT");
    }

    @When("the owner closes it")
    public void the_owner_closes() {
        close("OWNER");
    }

    private void close(String by) {
        timed(() -> world.answered(world.business().body(Map.of("by", by)).post("/customers/{id}/closure", world.client())));
    }

    private Duration took;

    private void timed(Runnable asks) {
        var asked = System.nanoTime();
        asks.run();
        took = Duration.ofNanos(System.nanoTime() - asked);
    }

    /** Less than the portals wait for: 7 seconds. */
    @Then("she did not wait more than 6 seconds")
    public void was_quick() {
        assertThat(took).isLessThan(Duration.ofSeconds(6));
    }

    @When("she opens it again")
    public void opens() {
        world.answered(open("CLIENT"));
    }

    @When("the owner opens it again")
    public void the_owner_opens() {
        world.answered(open("OWNER"));
    }

    private Response open(String by) {
        return world.business().queryParam("by", by).delete("/customers/{id}/closure", world.client());
    }

    @When("pta-booking answers again")
    public void planning_is_back() {
        MicrocksResource.planningAnswers();
        a_minute_later();
    }

    @When("e-mails can be sent again")
    public void mail_is_back() {
        ClosureMailServer.refuses = false;
        a_minute_later();
    }

    private void a_minute_later() {
        change(c -> new Closure(c.at(), c.by(), c.reopenedAt(), c.cancelled(), c.bookingTold(), c.trainingTold(), c.mailed(),
                c.triedAt().minus(Duration.ofMinutes(1))));
        service.settle().await().atMost(Duration.ofSeconds(30));
    }

    // --- what they know

    @Then("she reads that one session is too late to cancel, and that the other goes back on her pass")
    public void which_sessions() {
        world.answer().then().body("sessions.title", equalTo(List.of("Small group HIIT", "Small group HIIT")))
                .body("sessions.given", equalTo(List.of("TOO_LATE", "PASS")));
    }

    @Then("she reads that her pass and her invitation are of no use any more")
    public void pass_and_invitation() {
        world.answer().then().body("subscriptions.credits", equalTo(List.of(6))).body("invitations", equalTo(1));
    }

    @Then("she reads that her name is kept for two years")
    public void two_years() {
        world.answer().then().body("keptUntil", equalTo(LocalDate.now().plusYears(2).toString()));
    }

    @Then("nothing is closed until she confirms")
    public void nothing_closed() {
        world.answer().then().body("closed", equalTo(false));
        can_book();
    }

    @Then("she reads which sessions are cancelled, not that something is given back")
    public void included() {
        world.answer().then().body("sessions", hasSize(2)).body("subscriptions", hasSize(1));
    }

    @Then("she reads that her pass is of no use any more, and that her sessions are not known")
    public void sessions_unknown() {
        world.answer().then().body("subscriptions.credits", equalTo(List.of(6))).body("sessions", nullValue());
    }

    // --- what became of it

    @Then("it is closed")
    public void is_closed() {
        world.answer().then().statusCode(200).body("closed", equalTo(true));
        world.business().get("/customers/{id}", world.client()).then().statusCode(200).body("closing.by", equalTo("CLIENT"));
    }

    @Then("it was closed by herself")
    public void by_herself() {
        world.answer().then().statusCode(200).body("by", equalTo("CLIENT"));
    }

    @Then("her sessions are cancelled and her health answers erased")
    public void settled() {
        world.business().get("/customers/{id}/closure", world.client()).then().statusCode(200)
                .body("closed", equalTo(true)).body("settled", equalTo(true)).body("sessions.given", equalTo(List.of("TOO_LATE", "PASS")));
        assertThat(closure().bookingTold() && closure().trainingTold()).isTrue();
    }

    @Then("what she had booked before is cancelled all the same")
    public void cancelled_all_the_same() {
        assertThat(closure().closed()).isFalse();
        assertThat(closure().cancelled()).hasSize(2);
        assertThat(closure().settled()).isTrue();
    }

    @Then("she is not told yet")
    @Then("she gets no e-mail")
    public void not_told() {
        assertThat(world.mailsTo("Alice")).isZero();
    }

    @Then("she gets one e-mail which tells her so")
    public void one_mail() {
        assertThat(mail().getText()).contains("Small group HIIT");
    }

    @Then("the business has no request from her")
    public void no_request() {
        world.business().get("/customers/{id}/subscription-requests?status=PENDING", world.client()).then().statusCode(200)
                .body("findAll { it.status == 'PENDING' }", empty());
    }

    @Then("Carol's invitation is of no use any more")
    public void invitation_is_over() {
        var token = world.link("Carol", "invitation");
        world.business().body(Map.of("token", token)).post("/invitations/lookup").then().statusCode(200).body("state", equalTo("CANCELLED"));
    }

    @Then("Carol can still use her gift")
    public void gift_is_good() {
        world.business().body(Map.of("token", gift, "customer", world.speakOf("Carol"))).post("/gifts/acceptance").then().statusCode(200);
    }

    // --- refused

    @When("^she wants to (book a session|buy a pass|ask for a pass|invite a friend|offer a pass|use a gift|be given a free pass)$")
    public void wants_to(String what) {
        var client = world.client();
        var herself = Map.of("kind", "CUSTOMER", "id", client);
        world.answered(switch (what) {
            // as pta-booking asks what would pay for it
            case "book a session" -> bookable();
            case "buy a pass" -> world.wantsToBuy(World.PERSONAL_TRAINING_CARD);
            case "ask for a pass" -> world.business().body(Map.of("articleId", World.MONTHLY)).post("/customers/{id}/subscription-requests", client);
            case "invite a friend" -> {
                invitations.clients_may();
                yield world.business().body(Map.of("address", world.address("Carol"), "language", "en", "inviter", herself)).post("/invitations");
            }
            case "offer a pass" -> world.business().body(Map.of("address", world.address("Carol"), "language", "en", "article", World.CARD, "giver", herself)).post("/gifts");
            case "use a gift" -> {
                gifts.offers("the owner", "pass");
                yield world.business().body(Map.of("token", world.link("Carol", "gift"), "customer", client)).post("/gifts/acceptance");
            }
            default -> world.business().body(Map.of("articleId", World.BOOTCAMP)).post("/customers/{id}/free-passes", client);
        });
    }

    @Then("it is refused, as her account is closed")
    public void is_refused() {
        if (world.answer().statusCode() == 200) world.answer().then().body("possible", equalTo(false)).body("reason", equalTo("ACCOUNT_CLOSED"));
        else world.answer().then().statusCode(409).body("code", equalTo("AccountClosed"));
    }

    @Then("it is refused, as only the business opens it again")
    public void only_the_business() {
        world.answer().then().statusCode(409).body("code", equalTo("ClosedByBusiness"));
    }

    @When("a payment she had started is received")
    public void payment_received() {
        world.answered(world.pay(World.PERSONAL_TRAINING_CARD, null, UUID.randomUUID().toString()));
    }

    @Then("she holds what she paid for")
    public void holds_it() {
        world.answer().then().statusCode(200);
        assertThat(world.subscriptions()).hasSize(2);
    }

    @Then("she can book with her pass again")
    public void can_book() {
        bookable().then().statusCode(200).body("credits", equalTo(List.of(6)));
    }

    private Response bookable() {
        return world.business().queryParam("at", LocalDate.now().toString()).get("/customers/{id}/subscriptions", world.client());
    }

    // --- the e-mail

    @Then("she reads that her account is closed as she asked, and how to come back")
    public void as_she_asked() {
        assertThat(mail().getSubject()).isEqualTo("Your account at Fabien Gérard is closed");
        assertThat(mail().getText()).contains("As you asked, your account at Fabien Gérard is closed.", "sign in and open your account again",
                "https://fabien-gerard.localhost/");
        assertThat(mail().getFrom()).startsWith("Fabien Gérard <");
        assertThat(mail().getReplyTo()).isNotBlank();
    }

    @Then("she reads what became of her two sessions")
    public void her_sessions() {
        assertThat(mail().getText()).contains("These sessions, which you had booked, are cancelled:\n\nSmall group HIIT\n",
                "\nIt was too late to cancel it: it is not given back.\n", "\nIt is back on your pass.\n");
    }

    @Then("she reads what is erased, and what is kept until when")
    public void erased_and_kept() {
        assertThat(mail().getText()).contains("Your training profile, if you had filled one in, is erased.",
                "We keep your name and contact details until ", String.valueOf(LocalDate.now().plusYears(2).getYear()));
        assertThat(mail().getHtml()).contains("<html lang=\"en\">", "Your training profile, if you had filled one in, is erased.");
    }

    @Then("she reads in German that only the business can open it again")
    public void in_german() {
        assertThat(mail().getSubject()).isEqualTo("Ihr Konto bei Fabien Gérard ist geschlossen");
        assertThat(mail().getText()).contains("Fabien Gérard hat Ihr Konto geschlossen.", "Nur Fabien Gérard kann Ihr Konto wieder öffnen.")
                .doesNotContain("https://");
    }

    private Mail mail() {
        assertThat(world.mailsTo("Alice")).as("e-mails to Alice").isEqualTo(1);
        return mailbox.getMailsSentTo(world.address("Alice")).getFirst();
    }

    private Closure closure() {
        return world.stored(() -> customers.findOne(id())).closure();
    }

    private void change(UnaryOperator<Closure> change) {
        world.stored(() -> customers.change(id(), c -> c.settling(c.closure().at(), change)));
    }

    private CustomerId id() {
        return new CustomerId(UUID.fromString(world.client()));
    }
}
