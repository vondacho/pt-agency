package ch.obya.pta.acceptance;

import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.Before;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;

import ch.obya.pta.customer.Tenancy;

import static org.assertj.core.api.Assertions.assertThat;

/** Somebody's second factor is removed, and they are told. */
public class SecondFactorSteps {

    private static final String LUCIA = "lucia@example.ch";
    private static final String GERMAN_READER = "greta@example.ch";

    @Inject
    World world;
    @Inject
    MockMailbox mailbox;

    @Before("@second-factor")
    public void nothing_sent() {
        mailbox.clear();
    }

    @When("Fabien has Lucia's second factor removed")
    public void the_coach_s() {
        world.business().body(Map.of("address", LUCIA)).post("/second-factor-removals").then().statusCode(204);
    }

    @When("Fabien has the second factor of a client who reads German removed")
    public void the_client_s() {
        world.business().body(Map.of("address", GERMAN_READER, "language", "de")).post("/second-factor-removals").then().statusCode(204);
    }

    @When("the demonstration business has a second factor removed")
    public void at_the_demo() {
        Tenancy.as("demo-studio").contentType("application/json").body(Map.of("address", LUCIA)).post("/second-factor-removals")
                .then().statusCode(502);
    }

    @Then("she reads that it was removed, and what to do if she did not ask for it")
    public void she_reads_it() {
        // Fabien's site speaks French first
        assertThat(theMailTo(LUCIA).getSubject()).isEqualTo("Votre second facteur a été retiré");
        assertThat(theMailTo(LUCIA).getText()).contains("Vous ne l’aviez pas demandé ? Choisissez tout de suite un nouveau mot de passe");
        assertThat(theMailTo(LUCIA).getHtml()).contains("<html lang=\"fr\">");
    }

    @Then("the answer she writes about it goes to Fabien's business")
    public void answers_go_to_the_business() {
        assertThat(theMailTo(LUCIA).getReplyTo()).isNotBlank();
        assertThat(theMailTo(LUCIA).getFrom()).startsWith("Fabien Gérard");
    }

    @Then("the client reads it in German")
    public void in_german() {
        assertThat(theMailTo(GERMAN_READER).getSubject()).isEqualTo("Ihr zweiter Faktor wurde entfernt");
    }

    @Then("nobody is written to")
    public void nothing_leaves() {
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }

    private Mail theMailTo(String address) {
        assertThat(mailbox.getMailsSentTo(address)).hasSize(1);
        return mailbox.getMailsSentTo(address).getFirst();
    }
}
