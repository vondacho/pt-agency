package ch.obya.pta.acceptance;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;

import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.repository.GiftRepository;
import ch.obya.pta.customer.domain.repository.InvitationRepository;
import ch.obya.pta.customer.domain.repository.RewardRepository;
import ch.obya.pta.customer.domain.vo.RewardSettings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

/** Invitations of new clients, and what the client who invited them gets. */
public class InvitationSteps {

    private static final Map<String, Object> OWNER = Map.of("kind", "OWNER", "id", "account-1", "name", "François");

    @Inject
    World world;
    @Inject
    CatalogueSteps catalogue;
    @Inject
    InvitationRepository invitations;
    @Inject
    GiftRepository gifts;
    @Inject
    RewardRepository rewards;

    /** The scenarios share the business: its e-mails of the day, and what its owner decided. */
    @Before("@invitations or @gifts or @rewards")
    public void nothing_sent_nor_decided() {
        world.stored(invitations::all).forEach(i -> world.stored(() -> invitations.remove(i.id())));
        world.stored(gifts::all).forEach(g -> world.stored(() -> gifts.remove(g.id())));
        world.stored(() -> rewards.save(RewardSettings.DEFAULT));
    }

    // --- what the owner decides

    @Given("^an invitation gives one Bootcamp class$|^the owner does not let clients invite$")
    public void clients_may_not() {
        decide(false);
    }

    @Given("^clients may invite$|^the limit is 5 people a year$")
    public void clients_may() {
        decide(true);
    }

    private void decide(boolean clients) {
        world.business().body(Map.of("sessions", List.of(World.BOOTCAMP), "clientsMayInvite", clients,
                "perClientPerYear", 5, "perCoachPerYear", 5, "perStaffPerYear", 5)).put("/invitation-settings").then().statusCode(200);
    }

    @Given("the owner rewards invitations")
    public void rewards_invitations() {
        world.business().body(Map.of("forInvitations", true, "forGifts", Map.of())).put("/reward-settings").then().statusCode(200);
    }

    // --- inviting

    private Response invite(Map<String, Object> inviter, String guest) {
        return world.business().body(Map.of("address", world.address(guest), "language", "en", "inviter", inviter)).post("/invitations");
    }

    private Map<String, Object> client(String name) {
        return Map.of("kind", "CUSTOMER", "id", world.speakOf(name));
    }

    private Map<String, Object> inviter(String who) {
        return switch (who) {
            case "a client" -> client("Alice");
            case "a coach" -> Map.of("kind", "COACH", "id", "account-2", "name", "Lea");
            case "the staff" -> Map.of("kind", "STAFF", "id", "account-3", "name", "Dana");
            default -> OWNER;
        };
    }

    @Given("^(Alice|Bob) invited Carol$")
    public void invited(String name) {
        invite(client(name), "Carol").then().statusCode(201);
    }

    @Given("^Alice invited Carol (\\d+) days ago$")
    public void invited_days_ago(int days) {
        invited("Alice");
        var ago = Duration.ofDays(days);
        var sent = world.stored(invitations::all).getFirst();
        world.stored(() -> invitations.change(sent.id(), i -> new Invitation(i.id(), i.tokenHash(), i.addressKey(), i.address(),
                i.inviter(), i.language(), i.sessions(), i.sentAt().minus(ago), i.expiresAt().minus(ago), i.status(), i.usedBy(),
                i.usedAt(), i.session(), i.passGiven())));
    }

    @Given("the owner invited Carol, then cancelled the invitation")
    public void invited_then_cancelled() {
        String id = invite(OWNER, "Carol").then().statusCode(201).extract().path("id");
        world.business().delete("/invitations/{id}", id).then().statusCode(204);
    }

    @Given("^(a client|a coach|the staff|the owner) has invited 5 people this year$")
    public void has_invited_five(String who) {
        for (int i = 1; i <= 5; i++) invite(inviter(who), "guest " + i).then().statusCode(201);
    }

    @When("^(a client|a coach|the staff|the owner) invites one more$")
    public void invites_one_more(String who) {
        world.answered(invite(inviter(who), "one more"), "InvitationLimitReached");
    }

    @When("^Alice invites (Carol|Bob)$")
    public void invites(String guest) {
        world.answered(invite(client("Alice"), guest), "ClientsMayNotInvite");
    }

    // --- registering with the link

    private Response accept(String token, boolean registering) {
        return world.business().body(Map.of("token", token, "customer", world.client(), "session", World.BOOTCAMP,
                "registering", registering)).post("/invitations/acceptance");
    }

    @When("Carol registers with the link and chooses the Bootcamp class")
    public void registers() {
        world.speakOf("Carol");
        world.answered(accept(world.link("Carol", "invitation"), true));
    }

    @When("someone else registers with the same link")
    public void someone_else_registers() {
        world.speakOf("someone else");
        world.answered(accept(world.link("Carol", "invitation"), true));
    }

    @When("she tries again once it answers")
    public void tries_again() {
        world.answer().then().statusCode(502).body("code", equalTo("ServiceUnavailable"));
        assertThat(world.subscriptions()).isEmpty();
        catalogue.answers_again();
        accept(world.link("Carol", "invitation"), false).then().statusCode(200);
    }

    // --- the friend's bookings

    @Given("Carol's booking with her free pass is confirmed")
    public void books_with_the_free_pass() {
        world.speakOf("Carol");
        world.speakOfPass((String) ((Map<?, ?>) world.subscriptions().getFirst().get("id")).get("id"));
        world.send(world.booked()).join();
    }

    @When("Carol cancels her booking")
    public void cancels() {
        world.send(world.cancelled()).join();
        assertThat(world.passSpokenOf()).containsEntry("credits", 1);
    }

    // --- what comes of it

    @Then("they get no free pass")
    public void get_nothing() {
        world.answer().then().statusCode(409).body("code", equalTo("InvitationNotOpen"));
        assertThat(world.subscriptions()).isEmpty();
    }

    @Then("it is refused")
    public void is_refused() {
        world.answer().then().body("code", equalTo(world.reason()));
        assertThat(world.answer().statusCode()).isBetween(400, 499);
    }

    @Then("it is sent")
    public void is_sent() {
        world.answer().then().statusCode(201).body("state", equalTo("SENT"));
    }

    @Then("she is told this address can't be invited, and not why")
    public void is_not_told_why() {
        world.answer().then().statusCode(409).body("code", equalTo("AddressNotInvitable"), "detail", equalTo("This address can't be invited."));
    }

    @Then("Alice may choose one free class")
    public void may_choose() {
        earnedByAlice().then().body("size()", equalTo(1), "[0].kind", equalTo("SESSION"), "[0].state", equalTo("TO_CHOOSE"),
                "[0].sessions", equalTo(List.of(World.BOOTCAMP)));
    }

    @Then("Alice has earned nothing")
    public void has_earned_nothing() {
        earnedByAlice().then().statusCode(200).body("size()", equalTo(0));
    }

    private Response earnedByAlice() {
        return world.business().queryParam("client", world.speakOf("Alice")).get("/rewards");
    }
}
