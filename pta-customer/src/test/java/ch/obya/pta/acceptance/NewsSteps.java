package ch.obya.pta.acceptance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import jakarta.inject.Inject;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.smallrye.mutiny.Uni;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.Tenancy;
import ch.obya.pta.customer.application.NewsService;
import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.NewsRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.EmailAddress;

import static org.assertj.core.api.Assertions.assertThat;

/** What pta-booking has clients told, and what they find in their mailbox. */
@ScenarioScope
public class NewsSteps {

    private static final LocalDateTime MONDAY = LocalDateTime.of(2030, 1, 7, 18, 30);

    @Inject
    World world;
    @Inject
    PassSteps passes;
    @Inject
    MockMailbox mailbox;
    @Inject
    NewsService service;
    @Inject
    NewsRepository news;
    @Inject
    CustomerRepository customers;
    @Inject
    Tenants tenants;

    private String name;
    private String business = Tenancy.FABIEN;
    private JsonObject message;

    @After("@news")
    public void the_mail_server_is_back() {
        MailServer.refuses = false;
    }

    @Given("Alice last used the site in German")
    public void uses_the_site_in_german() {
        speakOf("Alice");
        uses("en");
        uses("de");
    }

    @Given("the business speaks French first")
    public void speaks_french_first() {
        // pta-tenant's example of Fabien Gérard: French, English, German
    }

    @Given("nobody knows Bob's language")
    public void nobody_knows() {
        speakOf("Bob");
    }

    @Given("the mail server refuses e-mails")
    public void refuses() {
        MailServer.refuses = true;
    }

    @Given("the mail server was down until Alice's class had started")
    public void down_until_it_started() {
        refuses();
        alice_this_evening();
        change(n -> with(n, LocalDateTime.now(News.ZONE).minusMinutes(1), n.triedAt()));
        the_mail_server_is_back();
        tell();
    }

    @When("her class is cancelled")
    @When("his class is cancelled")
    public void is_cancelled() {
        told("CANCELLED", session(MONDAY).put("status", "WAITING").put("paid", "NOTHING"), null);
        tell();
    }

    @When("Alice's class, booked with her pass, is cancelled with the word {string}")
    public void cancelled_with_a_word(String word) {
        passes.has_a_pass("Alice");
        name = "Alice";
        told("CANCELLED", session(MONDAY).put("status", "BOOKED").put("paid", "PASS").put("subscription", world.pass()), word);
        tell();
    }

    @When("Alice's class is moved to another day and place")
    public void moved() {
        speakOf("Alice");
        uses("en");
        told("MOVED", session(MONDAY.plusDays(1).withHour(19)).put("status", "BOOKED").put("place", "Studio Lausanne").put("address", "Rue du Lac 1, 1000 Lausanne")
                .put("before", new JsonObject().put("start", MONDAY.toString()).put("stop", MONDAY.plusHours(1).toString()).put("place", "Parc de Milan")), null);
        tell();
    }

    @When("Alice gets a seat from the waiting list")
    public void gets_a_seat() {
        speakOf("Alice");
        uses("en");
        told("SEATED", session(MONDAY).put("status", "BOOKED"), null);
        tell();
    }

    @When("enough people have signed up for Alice's class")
    public void is_confirmed() {
        speakOf("Alice");
        uses("en");
        told("CONFIRMED", session(MONDAY).put("status", "BOOKED"), null);
        tell();
    }

    @When("another coach, Marco, is given Alice's personal training with the word {string}")
    public void another_coach(String word) {
        speakOf("Alice");
        told("COACH", session(MONDAY).put("status", "BOOKED").put("coach", "Marco"), word);
        tell();
    }

    @When("Alice's personal training is moved to another day, with another coach, Marco")
    public void moved_with_another_coach() {
        speakOf("Alice");
        uses("en");
        told("MOVED", session(MONDAY.plusDays(1)).put("status", "BOOKED").put("coach", "Marco")
                .put("before", new JsonObject().put("start", MONDAY.toString()).put("stop", MONDAY.plusHours(1).toString()).put("place", "Parc de Milan")), null);
        tell();
    }

    @Then("she reads that Marco leads it, and when and where it is")
    public void who_leads_it() {
        assertThat(mail().getSubject()).isEqualTo("Changement de coach : Bootcamp, lundi 7 janvier 2030");
        assertThat(mail().getText()).contains("Bootcamp\nlundi 7 janvier 2030, 18:30–19:30\nParc de Milan\nDésormais avec : Marco\n");
        assertThat(mail().getHtml()).contains("Désormais avec : Marco");
    }

    @Then("she reads in the same e-mail when and where it was, and that Marco leads it now")
    public void moved_and_who_leads_it() {
        assertThat(mail().getText()).contains("Tuesday 8 January 2030, 18:30–19:30\nParc de Milan\nNow with: Marco\n", "Before: Monday 7 January 2030");
    }

    @When("the same news of Alice's class comes twice")
    public void comes_twice() {
        speakOf("Alice");
        is_cancelled();
        world.send("client-news", message).join();
        tell();
    }

    @When("Alice's class of this evening is cancelled")
    public void alice_this_evening() {
        speakOf("Alice");
        told("CANCELLED", session(LocalDateTime.now(News.ZONE).plusHours(3)).put("status", "BOOKED").put("paid", "ONLINE"), null);
        tell();
        assertThat(world.mailsTo("Alice")).isZero();
    }

    @When("the mail server is back")
    public void is_back() {
        the_mail_server_is_back();
        tell();
        assertThat(world.mailsTo("Alice")).as("tried again at once").isZero();
        // five minutes later
        change(n -> with(n, n.sessions().getFirst().start(), n.triedAt().minus(Duration.ofMinutes(5))));
        tell();
    }

    @When("a class of a demonstration business is cancelled")
    public void of_a_demonstration() {
        business = "demo-studio";
        name = "Dora";
        var dora = Samples.oneCustomer.get();
        dora.modify().reconnect(new EmailAddress(world.address(name)), null).done();
        in(() -> customers.save(dora));
        told(dora.id().id().toString(), "CANCELLED", session(MONDAY).put("status", "BOOKED").put("paid", "NOTHING"), null);
        tell();
    }

    @Then("she gets the e-mail in German")
    public void in_german() {
        assertThat(mail().getSubject()).startsWith("Abgesagt: Bootcamp, Montag, 7. Januar 2030");
        assertThat(mail().getText()).contains("Fabien Gérard hat dieses Training abgesagt:", "18:30–19:30", "Es wurde nichts abgezogen.");
        assertThat(mail().getHtml()).contains("<html lang=\"de\">");
    }

    @Then("he gets the e-mail in French")
    public void in_french() {
        assertThat(mail().getSubject()).startsWith("Annulée : Bootcamp, lundi 7 janvier 2030");
        assertThat(mail().getHtml()).contains("<html lang=\"fr\">").contains("Fabien Gérard a annulé cette séance");
    }

    @Then("she reads which class it was, and that it is back on her pass")
    public void which_class() {
        assertThat(mail().getText()).contains("Bootcamp\nlundi", "18:30–19:30\nParc de Milan\n", "de retour sur votre carte")
                .contains("https://fabien-gerard.localhost/");
    }

    @Then("she reads {string}")
    public void reads(String word) {
        assertThat(mail().getText()).contains("Un mot de Fabien Gérard :\n" + word + "\n");
        assertThat(mail().getHtml()).contains(word);
    }

    @Then("the answer she writes goes to the business")
    public void answers() {
        assertThat(mail().getReplyTo()).isNotBlank();
        assertThat(mail().getFrom()).startsWith("Fabien Gérard <");
    }

    @Then("she reads when and where it was, and when and where it is now")
    public void before_and_now() {
        assertThat(mail().getSubject()).isEqualTo("Changed: Bootcamp, Monday 7 January 2030");
        assertThat(mail().getText()).contains("Tuesday 8 January 2030, 19:30–20:30\nStudio Lausanne, Rue du Lac 1, 1000 Lausanne\n",
                "Before: Monday 7 January 2030, 18:30–19:30, Parc de Milan\n");
    }

    @Then("she reads until when she can still cancel it")
    public void until_when() {
        // the Bootcamp: 12 hours before
        assertThat(mail().getText()).contains("You can cancel until Tuesday 8 January 2030, 07:30.");
    }

    @Then("she reads that she has a place")
    public void has_a_place() {
        assertThat(mail().getSubject()).isEqualTo("You have a place: Bootcamp, Monday 7 January 2030");
        assertThat(mail().getText()).contains("A place is free at Fabien Gérard, and it is yours:");
    }

    @Then("she reads that it takes place")
    public void takes_place() {
        assertThat(mail().getSubject()).isEqualTo("Confirmed: Bootcamp, Monday 7 January 2030");
        assertThat(mail().getText()).contains("your session takes place.");
    }

    @Then("she gets one e-mail")
    @Then("she gets the e-mail")
    public void gets_one() {
        assertThat(mail()).isNotNull();
        nothing_is_kept();
    }

    @Then("she gets no e-mail about it")
    @Then("no e-mail leaves")
    public void gets_none() {
        assertThat(world.mailsTo(name)).isZero();
        nothing_is_kept();
    }

    /** What the e-mail said is erased. */
    private void nothing_is_kept() {
        var kept = in(() -> news.findOne(id()));
        assertThat(kept.open()).isFalse();
        assertThat(kept.client()).isNull();
        assertThat(kept.sessions()).isEmpty();
    }

    private Mail mail() {
        assertThat(world.mailsTo(name)).as("e-mails to " + name).isEqualTo(1);
        return mailbox.getMailsSentTo(world.address(name)).getFirst();
    }

    private void speakOf(String who) {
        name = who;
        world.speakOf(who);
    }

    /** As the customers' portal tells. */
    private void uses(String language) {
        world.business().body(Map.of("language", language)).put("/customers/{id}/language", world.client()).then().statusCode(204);
    }

    private static JsonObject session(LocalDateTime start) {
        var from = start.truncatedTo(ChronoUnit.MINUTES);
        return new JsonObject().put("id", UUID.randomUUID().toString()).put("article", World.BOOTCAMP).put("title", "Bootcamp")
                .put("start", from.toString()).put("stop", from.plusHours(1).toString()).put("place", "Parc de Milan");
    }

    private void told(String kind, JsonObject session, String word) {
        told(world.client(), kind, session, word);
    }

    /** As pta-booking says it. */
    private void told(String client, String kind, JsonObject session, String word) {
        message = new JsonObject().put("id", UUID.randomUUID().toString()).put("type", "ClientNews").put("occurredAt", Instant.now().toString())
                .put("tenant", business).put("participant", client).put("news", kind).put("sessions", new JsonArray().add(session));
        if (word != null) message.put("word", word);
        world.send("client-news", message).join();
    }

    private void tell() {
        service.tell().await().atMost(Duration.ofSeconds(30));
    }

    private UUID id() {
        return UUID.fromString(message.getString("id"));
    }

    private void change(UnaryOperator<News> change) {
        in(() -> news.change(id(), change));
    }

    private static News with(News n, LocalDateTime start, Instant triedAt) {
        var sessions = n.sessions().stream().map(s -> new News.Session(s.id(), s.article(), s.title(), start, start.plusHours(1), s.place(), s.address(),
                s.before(), s.status(), s.paid(), s.subscription(), s.coach())).toList();
        return new News(n.id(), n.kind(), n.client(), n.word(), sessions, n.receivedAt(), triedAt, n.open());
    }

    private <T> T in(Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of(business), work).await().atMost(Duration.ofSeconds(10));
    }
}
