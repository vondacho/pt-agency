package ch.obya.pta.acceptance;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import jakarta.inject.Inject;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

import static ch.obya.pta.acceptance.World.as;
import static ch.obya.pta.acceptance.World.exercise;
import static ch.obya.pta.acceptance.World.read;
import static ch.obya.pta.acceptance.World.write;
import static org.assertj.core.api.Assertions.assertThat;

/** Camille's training profile, and Lea's review of it. */
@ScenarioScope
public class ProfileSteps {

    private static final String PROFILE = "/customers/{id}/anamnesis";
    private static final int TIMES = 10;

    @Inject
    World world;

    private JsonPath sent;
    private String jump;
    private Instant closed;

    private Response send(String client, Map<String, Object> more) {
        return send(world.lucia(), client, more);
    }

    private static Response send(String business, String client, Map<String, Object> more) {
        var answers = new HashMap<String, Object>(Map.of("consent", true, "level", "BEGINNER", "goals", List.of("CARDIO")));
        answers.putAll(more);
        return as(business).body(answers).put(PROFILE, client);
    }

    private JsonPath profile() {
        return read(world.lucia(), PROFILE, world.camille());
    }

    private long toReview(String client) {
        return read(world.lucia(), "/anamneses/to-review").getList("customer").stream().filter(client::equals).count();
    }

    @When("Camille sends her profile without her consent")
    public void sends_without_consent() {
        world.answered(send(world.camille(), Map.of("consent", false)));
    }

    @Then("it is refused, and nothing is kept")
    public void nothing_is_kept() {
        world.answer().then().statusCode(400);
        as(world.lucia()).get(PROFILE, world.camille()).then().statusCode(404);
    }

    @Given("Camille has sent her profile")
    @Given("Lea is reading Camille's profile")
    public void has_sent() {
        send(world.camille(), Map.of("screening", Map.of("CHEST_PAIN", false))).then().statusCode(200);
        sent = profile();
    }

    @When("Lea reviews it and adds a goal")
    public void reviews() {
        assertThat(toReview(world.camille())).isEqualTo(1);
        review(Map.of("goals", List.of("CARDIO", "BALANCE"))).then().statusCode(200);
    }

    /** As the coaches' portal sends it: the whole form, and which profile was on screen. */
    private Response review(Map<String, Object> more) {
        var review = new HashMap<String, Object>(Map.of("coach", "lea", "level", "BEGINNER", "conditions", sent.getList("conditions"),
                "read", Map.of("version", sent.getInt("version"), "submittedAt", sent.getString("submittedAt"))));
        review.putAll(more);
        return as(world.lucia()).body(review).post(PROFILE + "/review", world.camille());
    }

    @Then("it is no longer to review")
    public void no_longer_to_review() {
        assertThat(toReview(world.camille())).isZero();
        assertThat(profile().getList("goals", String.class)).containsExactlyInAnyOrder("CARDIO", "BALANCE");
    }

    @Then("Camille's consent and health answers are as she gave them")
    public void hers_stay() {
        assertThat(profile().getMap("consent")).isEqualTo(sent.getMap("consent"));
        assertThat(profile().getMap("screening")).isEqualTo(sent.getMap("screening"));
    }

    @When("Camille answers yes to a health question")
    public void answers_yes() {
        send(world.camille(), Map.of("screening", Map.of("CHEST_PAIN", true))).then().statusCode(200);
    }

    @Then("Lea is told that a doctor comes first")
    public void a_doctor_first() {
        assertThat(profile().getBoolean("doctorFirst")).isTrue();
    }

    @Given("Camille says that her knee hurts")
    public void her_knee_hurts() {
        send(world.camille(), Map.of("conditions", List.of("KNEE"))).then().statusCode(200);
    }

    @When("Lea looks at the library for her")
    public void looks_at_the_library() {
        jump = write(world.lucia(), exercise("Squat jump", "PRIVATE", Map.of("contraindications", List.of("KNEE", "HEART"))));
        write(world.lucia(), "Hip circles", "PRIVATE");
    }

    @Then("exercises that may not suit a knee are flagged, not hidden")
    public void flagged_not_hidden() {
        var fittings = read(world.lucia(), "/customers/{id}/exercises", world.camille());
        assertThat(fittings.getList("exercise.id")).hasSize(2);
        assertThat(fittings.getList("find { it.exercise.id == '" + jump + "' }.flags", String.class)).containsExactly("KNEE");
        assertThat(fittings.getList("find { it.exercise.id != '" + jump + "' }.flags")).isEmpty();
    }

    @When("Camille adds that her knee hurts, then Lea saves her review")
    public void changed_then_reviewed() {
        her_knee_hurts();
        world.answered(review(Map.of()));
    }

    @Then("the review is refused, and Lea is asked to read the new profile")
    public void the_review_is_refused() {
        world.answer().then().statusCode(409);
        assertThat(world.answer().jsonPath().getString("code")).isEqualTo("ProfileChanged");
        assertThat(toReview(world.camille())).isEqualTo(1);
    }

    @Then("the painful knee is kept")
    public void the_knee_is_kept() {
        assertThat(profile().getList("conditions", String.class)).containsExactly("KNEE");
    }

    /** Several times: at the same time is a matter of luck. */
    @When("Camille sends her profile twice at the same time")
    public void sends_twice() {
        var business = world.lucia(); // asked for here: two threads asking first would each have a world of their own
        for (int i = 0; i < TIMES; i++) {
            var client = UUID.randomUUID().toString();
            var one = CompletableFuture.supplyAsync(() -> send(business, client, Map.of()).statusCode());
            var other = CompletableFuture.supplyAsync(() -> send(business, client, Map.of()).statusCode());
            assertThat(List.of(one.join(), other.join())).containsExactly(200, 200);
            assertThat(toReview(client)).isEqualTo(1);
            assertThat(read(world.lucia(), PROFILE + "/history", client).getList("version")).hasSize(2);
        }
    }

    @Then("both are accepted, and one profile is to review")
    public void one_to_review() {
        assertThat(read(world.lucia(), "/anamneses/to-review").getList("customer")).hasSize(TIMES);
    }

    @When("Camille closes her account")
    public void closes_her_account() {
        told(Instant.now());
    }

    @Given("Camille has closed her account, then opened it again")
    public void closed_then_opened() {
        has_sent();
        closed = Instant.now();
    }

    @When("pta-training is told only now of the closing")
    public void told_late() {
        told(closed);
    }

    @Then("her new profile is kept")
    public void the_new_one_is_kept() {
        assertThat(profile().getString("submittedAt")).isEqualTo(sent.getString("submittedAt"));
        assertThat(read(world.lucia(), PROFILE + "/history", world.camille()).getList("")).hasSize(1);
    }

    /** By pta-customer. */
    private void told(Instant before) {
        as(world.lucia()).body(Map.of("before", before.toString())).post("/customers/{id}/closure", world.camille()).then().statusCode(204);
    }

    @When("Camille erases her profile")
    public void erases() {
        has_sent();
        has_sent();
        as(world.lucia()).delete(PROFILE, world.camille()).then().statusCode(204);
    }

    @Then("none of its versions is left")
    public void none_is_left() {
        assertThat(read(world.lucia(), PROFILE + "/history", world.camille()).getList("")).isEmpty();
    }
}
