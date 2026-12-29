package ch.obya.pta.acceptance;

import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.Before;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkus.mailer.MockMailbox;

import ch.obya.pta.customer.Tenancy;

import static org.assertj.core.api.Assertions.assertThat;

/** Someone with an account joins the team of one more business. */
public class TeamSteps {

    private static final String LUCIA = "lucia@example.ch";

    @Inject
    World world;
    @Inject
    MockMailbox mailbox;

    @Before("@team")
    public void nothing_sent() {
        mailbox.clear();
    }

    @When("Fabien adds Lucia to his team as a coach")
    public void adds_a_coach() {
        world.business().body(Map.of("address", LUCIA, "roles", List.of("COACH"))).post("/team-welcomes").then().statusCode(204);
    }

    @Then("she reads that she coaches for him from now on, with her usual password")
    public void reads_it() {
        assertThat(mailbox.getMailsSentTo(LUCIA)).singleElement().satisfies(mail -> {
            // Fabien's site speaks French first
            assertThat(mail.getSubject()).isEqualTo("Vous travaillez maintenant pour Fabien Gérard");
            assertThat(mail.getText()).contains("comme coach.", "votre mot de passe habituel").doesNotContain("gestion", "Back-office");
            assertThat(mail.getHtml()).contains("https://fabien-gerard.localhost").contains("Mon espace coach");
        });
    }

    @Then("the answer she writes goes to Fabien's business")
    public void answers_go_to_the_business() {
        assertThat(mailbox.getMailsSentTo(LUCIA).getFirst().getReplyTo()).isNotBlank();
        assertThat(mailbox.getMailsSentTo(LUCIA).getFirst().getFrom()).startsWith("Fabien Gérard");
    }

    @When("the demonstration business adds someone to its team")
    public void a_demo_adds() {
        Tenancy.as("demo-studio").contentType("application/json").body(Map.of("address", LUCIA, "roles", List.of("STAFF"))).post("/team-welcomes")
                .then().statusCode(502);
    }

    @Then("nothing is sent")
    public void nothing_leaves() {
        assertThat(mailbox.getTotalMessagesSent()).isZero();
    }
}
