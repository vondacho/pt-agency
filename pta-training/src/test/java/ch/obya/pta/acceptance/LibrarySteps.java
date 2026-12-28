package ch.obya.pta.acceptance;

import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkiverse.cucumber.ScenarioScope;

import static ch.obya.pta.acceptance.World.as;
import static ch.obya.pta.acceptance.World.exercise;
import static ch.obya.pta.acceptance.World.library;
import static ch.obya.pta.acceptance.World.read;
import static ch.obya.pta.acceptance.World.rewrite;
import static ch.obya.pta.acceptance.World.write;
import static org.assertj.core.api.Assertions.assertThat;

/** A business's exercises, and those it shares. */
@ScenarioScope
public class LibrarySteps {

    private static final String VIDEO = "https://www.youtube.com/watch?v=MeIiIdhvXT4";

    @Inject
    World world;

    private String exercise;
    private String copy;
    private List<String> found;

    @When("Lea searches for exercises a beginner can do with a mat only")
    public void searches() {
        write(world.lucia(), exercise("Plank", "PRIVATE", Map.of("equipment", List.of("MAT"))));
        write(world.lucia(), exercise("Push-up", "PRIVATE", Map.of()));
        write(world.lucia(), exercise("Dragon flag", "PRIVATE", Map.of("equipment", List.of("MAT"), "level", "ADVANCED")));
        write(world.lucia(), exercise("Weighted plank", "PRIVATE", Map.of("equipment", List.of("MAT", "DUMBBELLS"))));
        found = as(world.lucia()).queryParam("level", "BEGINNER").queryParam("equipment", "NONE", "MAT").get("/exercises")
                .then().statusCode(200).extract().path("name.en");
    }

    @Then("she finds none that is harder or needs anything else")
    public void finds_what_fits() {
        assertThat(found).containsExactly("Plank", "Push-up");
    }

    @When("Lea looks for Fabien's private exercise")
    public void looks_for_a_private_one() {
        exercise = write(world.fabien(), "Pull-up", "PRIVATE");
        world.answered(as(world.lucia()).get("/exercises/{id}", exercise));
    }

    @Then("she does not find it")
    public void not_found() {
        world.answer().then().statusCode(404);
        assertThat(library(world.lucia())).doesNotContain(exercise);
    }

    @When("Lea adds a YouTube link and a picture to an exercise")
    public void adds_a_video_and_a_picture() {
        exercise = write(world.lucia(), "Salsa", "PRIVATE");
        as(world.lucia()).body(exercise("Salsa", "PRIVATE", Map.of("videoUrl", VIDEO))).put("/exercises/{id}", exercise).then().statusCode(200);
        World.addPicture(world.lucia(), exercise).then().statusCode(201);
    }

    @Then("the exercise shows both")
    public void shows_both() {
        var shown = read(world.lucia(), "/exercises/{id}", exercise);
        assertThat(shown.getString("videoUrl")).isEqualTo(VIDEO);
        as(world.lucia()).get("/exercises/{id}/pictures/{name}", exercise, shown.getString("pictures[0].name"))
                .then().statusCode(200).contentType("image/png");
    }

    @When("Lea writes an exercise with {}")
    public void writes_with_a_mistake(String mistake) {
        world.answered(switch (mistake) {
            case "no name" -> as(world.lucia()).body(Map.of("level", "BEGINNER")).post("/exercises");
            case "a video that is not on YouTube or Vimeo" -> as(world.lucia())
                    .body(exercise("Salsa", "PRIVATE", Map.of("videoUrl", "https://example.com/salsa.mp4"))).post("/exercises");
            case "a text file as its picture" -> as(world.lucia()).contentType("image/png").body("not a picture".getBytes())
                    .post("/exercises/{id}/pictures", write(world.lucia(), "Salsa", "PRIVATE"));
            case "a seventh picture" -> {
                var full = write(world.lucia(), "Salsa", "PRIVATE");
                for (int i = 0; i < 6; i++) World.addPicture(world.lucia(), full).then().statusCode(201);
                yield World.addPicture(world.lucia(), full);
            }
            default -> throw new IllegalArgumentException(mistake);
        });
    }

    /** The marketplace is everyone's: what a scenario shares leaves it. */
    @After
    public void no_longer_shared() {
        read(world.fabien(), "/exercises?visibility=SHARED").getList("id", String.class)
                .forEach(e -> as(world.fabien()).delete("/exercises/{id}", e).then().statusCode(204));
    }

    @Given("Fabien shares an exercise")
    public void shares() {
        exercise = write(world.fabien(), "Squat", "SHARED");
    }

    @Given("Lucia uses an exercise Fabien shares")
    public void uses_a_shared_one() {
        shares();
        as(world.lucia()).post("/marketplace/{id}/use", exercise).then().statusCode(200);
    }

    @When("Lucia uses it, then Fabien rewords it")
    public void uses_then_reworded() {
        as(world.lucia()).post("/marketplace/{id}/use", exercise).then().statusCode(200);
        rewrite(world.fabien(), exercise, "Deep squat", "SHARED").then().statusCode(200);
    }

    @When("Lucia copies it, then Fabien rewords it")
    public void copies_then_reworded() {
        copy = as(world.lucia()).body(Map.of("author", "lea")).post("/marketplace/{id}/copy", exercise).then().statusCode(201).extract().path("id");
        rewrite(world.fabien(), exercise, "Deep squat", "SHARED").then().statusCode(200);
    }

    @When("Fabien makes it private")
    public void makes_it_private() {
        rewrite(world.fabien(), exercise, "Squat", "PRIVATE").then().statusCode(200);
    }

    @When("Lucia looks at what other businesses share")
    public void looks_at_the_marketplace() {
        var shared = write(world.fabien(), "Squat", "SHARED");
        var hidden = List.of(write(world.fabien(), "Pull-up", "PRIVATE"), write(world.fabien(), "Deadlift", "FOR_SALE"));
        found = read(world.lucia(), "/marketplace").getList("id");
        assertThat(found).contains(shared);
        exercise = String.join(",", hidden);
    }

    @Then("Lucia's library shows Fabien's new words")
    public void shows_the_new_words() {
        var used = read(world.lucia(), "/exercises/{id}", exercise);
        assertThat(used.getString("name.en")).isEqualTo("Deep squat");
        assertThat(used.getString("owner")).isEqualTo(world.fabien());
    }

    @Then("she cannot change it")
    public void cannot_change_it() {
        rewrite(world.lucia(), exercise, "Mine", "PRIVATE").then().statusCode(400);
    }

    @Then("her copy keeps its words, is hers to change, and names Fabien as its source")
    public void the_copy_is_hers() {
        var hers = read(world.lucia(), "/exercises/{id}", copy);
        assertThat(hers.getString("name.en")).isEqualTo("Squat");
        assertThat(hers.getString("copiedFrom")).isEqualTo(world.fabien());
        rewrite(world.lucia(), copy, "My squat", "PRIVATE").then().statusCode(200);
    }

    @Then("no other business finds it, and Lucia still has it")
    public void only_lucia_has_it() {
        assertThat(read("someone-else", "/marketplace").getList("id")).doesNotContain(exercise);
        assertThat(library(world.lucia())).contains(exercise);
    }

    @Then("she sees none of Fabien's private exercises, and none for sale")
    public void sees_no_other() {
        assertThat(found).doesNotContain(exercise.split(","));
    }
}
