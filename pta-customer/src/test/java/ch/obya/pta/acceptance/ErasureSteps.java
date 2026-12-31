package ch.obya.pta.acceptance;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
import io.vertx.mutiny.sqlclient.Pool;

import ch.obya.pta.customer.application.ErasureService;
import ch.obya.pta.customer.domain.aggregate.News;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.vo.Closure;
import ch.obya.pta.customer.domain.vo.CustomerId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/** Who left long ago is forgotten: as {@link AccountSteps}, two years later. */
@ScenarioScope
public class ErasureSteps {

    @Inject
    World world;
    @Inject
    PassSteps passes;
    @Inject
    InvitationSteps invitations;
    @Inject
    AccountSteps accounts;
    @Inject
    ErasureService service;
    @Inject
    CustomerRepository customers;
    @Inject
    GiftRepository gifts;
    @Inject
    InvitationRepository sent;
    @Inject
    Pool database;

    /** the one she had when she left */
    private String former;
    /** the one she has since she came back */
    private String again;
    private UUID received;
    private List<String> hers = List.of();

    @Given("Alice Quenouille is a client, with 6 sessions left on her pass")
    public void is_a_client() {
        passes.has_sessions_left("Alice", 6);
        former = world.client();
        assertThat(world.business().body(described()).put("/customers/{id}", former).statusCode()).isEqualTo(204);
        hers = List.of("Quenouille", world.address("Alice"), "+41 79 987 65 01", "Chemin des Aulnes", "1987-06-05", "sore shoulder");
        hers.forEach(word -> assertThat(kept()).contains(word));
    }

    /** As she signs up on the site. */
    private Map<String, Object> described() {
        return Map.of("salutation", "Ms", "firstName", Map.of("content", "Alice"), "lastName", Map.of("content", "Quenouille"),
                "birth", Map.of("date", "1987-06-05"), "gender", "FEMALE", "email", Map.of("address", world.address("Alice")),
                "phone", Map.of("number", "+41799876501"), "notes", "sore shoulder",
                "delivery", Map.of("streetNo", "Chemin des Aulnes 7", "zip", "1003", "city", "Lausanne", "country", "CH"));
    }

    @Given("she offered Carol a pass, with the words {string}")
    public void offered(String words) {
        var gift = world.business().body(Map.of("address", world.address("Carol"), "language", "en", "article", World.CARD, "message", words,
                "giver", Map.of("kind", "CUSTOMER", "id", former))).post("/gifts").then().statusCode(201).extract().<String>path("id");
        world.business().put("/gifts/{id}/payment/{order}", gift, UUID.randomUUID().toString()).then().statusCode(200);
        assertThat(kept()).contains(words);
    }

    @Given("she invited Dora")
    public void invited() {
        invitations.clients_may();
        world.business().body(Map.of("address", world.address("Dora"), "language", "en", "inviter", Map.of("kind", "CUSTOMER", "id", former)))
                .post("/invitations").then().statusCode(201);
        world.speakOf("Alice");
    }

    /** Whom one scenario keeps, the next one would find. */
    @After("@accounts")
    public void leave_nothing() {
        if (former == null) return;
        for (var client : again == null ? List.of(former) : List.of(former, again)) world.stored(() -> customers.remove(new CustomerId(UUID.fromString(client))));
        world.stored(() -> gifts.givenBy(former)).forEach(g -> world.stored(() -> gifts.remove(g.id())));
        if (received != null) world.stored(() -> gifts.remove(received));
        world.stored(() -> sent.sentBy(former)).forEach(i -> world.stored(() -> sent.remove(i.id())));
    }

    @Given("she received a pass from Bob, with the words {string}")
    public void received(String words) {
        var gift = world.business().body(Map.of("address", world.address("Alice"), "language", "en", "article", World.CARD, "message", words,
                "giver", Map.of("kind", "OWNER", "id", UUID.randomUUID().toString(), "name", "Bob"))).post("/gifts").then().statusCode(201).extract().<String>path("id");
        received = UUID.fromString(gift);
        // she used it, but its words were not forgotten yet
        world.stored(() -> gifts.change(received, g -> new ch.obya.pta.customer.domain.aggregate.Gift(g.id(), g.tokenHash(), null, g.giver(), g.language(), g.message(),
                g.item(), g.createdAt(), g.sentAt(), g.expiresAt(), ch.obya.pta.customer.domain.aggregate.Gift.Status.USED, g.sends(), g.mailed(), g.sendingSince(), g.payment(),
                id().id(), Instant.now(), true, g.reward(), false)));
    }

    // --- long after

    @Given("she closed her account two years ago")
    public void left_two_years_ago() {
        left(LocalDate.now(News.ZONE).minusYears(2), closure -> closure);
    }

    @Given("she closed her account two years ago, but for a day")
    public void left_a_day_later() {
        left(LocalDate.now(News.ZONE).minusYears(2).plusDays(1), closure -> closure);
    }

    @Given("she closed her account two years ago, and opened it again since")
    public void came_back() {
        left(LocalDate.now(News.ZONE).minusYears(2).minusDays(1), closure -> closure.reopened(Instant.now()));
    }

    private void left(LocalDate day, UnaryOperator<Closure> since) {
        accounts.closes();
        world.answer().then().statusCode(200);
        // in the evening: the day counts, not the hour
        var at = day.atTime(23, 30).atZone(News.ZONE).toInstant();
        world.stored(() -> customers.change(id(), c -> {
            c.restore(since.apply(c.closure().toBuilder().at(at).build()));
            return c;
        }));
    }

    @Given("she was forgotten")
    public void was_forgotten() {
        left_two_years_ago();
        forgets();
        says_nothing();
    }

    @When("the business forgets its former clients")
    public void forgets() {
        service.forget().await().atMost(Duration.ofSeconds(60));
    }

    @When("pta-booking answers the next day")
    public void the_next_day() {
        MicrocksResource.planningAnswers();
        forgets();
    }

    // --- sooner

    @When("the owner has her forgotten at once")
    public void forgets_at_once() {
        world.answered(world.business().post("/customers/{id}/erasure", former));
    }

    @Then("it is refused, as her account is to be closed first")
    public void to_be_closed_first() {
        world.answer().then().statusCode(409).body("code", equalTo("AccountNotClosed"));
    }

    @Then("it is refused, as her account is still being closed")
    public void still_being_closed() {
        world.answer().then().statusCode(409).body("code", equalTo("ClosingUnderWay"));
    }

    // --- what is left

    @Then("nothing it keeps says who she was")
    public void says_nothing() {
        var kept = kept();
        hers.forEach(word -> assertThat(kept).doesNotContain(word));
        // nor her first name, on what she offered
        world.business().queryParam("giver", former).get("/gifts").then().statusCode(200).body("size()", equalTo(1)).body("[0].giver.name", nullValue());
        world.business().queryParam("inviter", former).get("/invitations").then().statusCode(200).body("size()", equalTo(1)).body("[0].inviter.name", nullValue());
    }

    @Then("it still knows who she was")
    public void still_knows() {
        var kept = kept();
        hers.forEach(word -> assertThat(kept).contains(word));
        assertThat(kept).contains("From your friend Quenouille");
    }

    /** Everything pta-customer keeps, whatever the table: a new one is looked into without a word here. */
    private String kept() {
        var tables = new ArrayList<String>();
        database.query("select table_name from information_schema.tables where table_schema = 'customer' and table_type = 'BASE TABLE'")
                .execute().await().atMost(Duration.ofSeconds(10)).forEach(row -> tables.add(row.getString(0)));
        assertThat(tables).contains("customer", "gift", "invitation", "reward", "news");
        var kept = new StringBuilder();
        tables.forEach(table -> database.query("select t::text from customer.\"" + table + "\" t").execute().await().atMost(Duration.ofSeconds(10))
                .forEach(row -> kept.append(row.getString(0).replace("\"\"", "\"")).append('\n')));
        return kept.toString();
    }

    @Then("the business still counts her, without a name, and her pass")
    public void still_counts() {
        counts(6);
    }

    @Then("the business still counts her, without a name, and her pass with {int} sessions")
    public void counts(int sessions) {
        world.business().get("/customers").then().statusCode(200)
                .body("find { it.id.id == '%s' }.closing.erased".formatted(former), equalTo(true))
                .body("find { it.id.id == '%s' }.lastName".formatted(former), nullValue());
        world.business().get("/customers/{id}", former).then().statusCode(200).body("closing.by", equalTo("CLIENT"));
        world.business().get("/customers/{id}/subscriptions", former).then().statusCode(200).body("credits", equalTo(List.of(sessions)));
    }

    @Then("pta-booking and pta-training have been told to forget her")
    public void told() {
        assertThat(closure().forgotten()).isTrue();
    }

    @Then("pta-booking is still to be told")
    public void still_to_be_told() {
        assertThat(closure().forgotten()).isFalse();
    }

    private Closure closure() {
        return world.stored(() -> customers.findOne(id())).closure();
    }

    // --- no way back

    @When("the owner writes a name on it")
    public void writes_a_name() {
        world.answered(world.business().queryParam("firstname", "Alice").patch("/customers/{id}/naming", former));
    }

    @Then("it is refused, as nobody is known by it any more")
    public void nobody() {
        assertThat(world.answer().statusCode()).isIn(400, 409);
        world.answer().then().body("detail", containsString("nobody is known by it any more"));
        says_nothing();
    }

    @When("she signs up again")
    public void signs_up() {
        again = world.business().body(described()).post("/customers").then().statusCode(201).extract().path("id");
    }

    @Then("she is a new client, with the same name and e-mail address")
    public void is_new() {
        assertThat(again).isNotEqualTo(former);
        world.business().queryParam("email", "eq:" + world.address("Alice")).get("/customers").then().statusCode(200)
                .body("id.id", equalTo(List.of(again))).body("lastName.content", equalTo(List.of("Quenouille")));
    }

    @Then("she may buy the trial, as anyone new")
    public void may_try() {
        world.business().queryParam("article", World.TRIAL).get("/customers/{id}/purchases/eligibility", again).then().statusCode(200).body("possible", equalTo(true));
    }

    private CustomerId id() {
        return new CustomerId(UUID.fromString(former));
    }
}
