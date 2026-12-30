package ch.obya.pta.callers;

import jakarta.inject.Inject;

import io.cucumber.java.Before;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.quarkus.vertx.http.HttpServer;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.caller.CallerKeys;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

/** Whoever calls the service, with their key or without. */
public class CallerSteps {

    static final CallerKeys KEYS = new CallerKeys(KnownCallersTest.MAIN_KEY);

    static RequestSpecification by(String caller) {
        return given().header(CallerKeys.CALLER, caller).header(CallerKeys.KEY, KEYS.of(caller));
    }

    private static final String BUSINESS = "/tenants/studio-nord";
    private Response answer;

    @Inject
    HttpServer server;


    @When("the customers' portal asks for Studio Nord")
    public void the_site_asks() {
        answer = by("pta-customers-portal").get(BUSINESS);
    }

    @Before
    public void studio_nord() {
        by("pta-admin-portal").contentType("application/json").body("{\"name\":\"Studio Nord\"}").put(BUSINESS)
                .then().statusCode(anyOf(is(200), is(201)));
    }

    @Then("it gets Studio Nord")
    public void it_gets_it() {
        answer.then().statusCode(200).body("name", is("Studio Nord"));
    }

    @When("a call comes without a caller's key")
    public void without_a_key() {
        answer = given().get(BUSINESS);
    }

    @When("a call says it is the back office, with another caller's key")
    public void with_anothers_key() {
        answer = given().header(CallerKeys.CALLER, "pta-backoffice-portal").header(CallerKeys.KEY, KEYS.of("pta-login")).get(BUSINESS);
    }

    @Then("it is refused, and nothing of the business is told")
    public void nothing_is_told() {
        answer.then().statusCode(401).body(not(containsString("Nord")));
    }

    @When("the customers' portal changes Studio Nord")
    public void the_site_changes_it() {
        answer = by("pta-customers-portal").contentType("application/json").body("{\"name\":\"Mine\"}").put(BUSINESS);
    }

    @Then("it is refused, and Studio Nord stays as it was")
    public void it_stays_as_it_was() {
        answer.then().statusCode(403);
        by("pta-customers-portal").get(BUSINESS).then().statusCode(200).body("name", is("Studio Nord"));
    }

    @When("the console registers Studio Sud")
    public void the_console_registers() {
        answer = by("pta-admin-portal").contentType("application/json").body("{\"name\":\"Studio Sud\"}").put("/tenants/studio-sud");
    }

    @Then("Studio Sud is registered")
    public void it_is_registered() {
        answer.then().statusCode(anyOf(is(200), is(201)));
        by("pta-customers-portal").get("/tenants/studio-sud").then().statusCode(200).body("name", is("Studio Sud"));
    }

    @When("the cluster asks for the service's health")
    public void asks_for_its_health() {
        answer = given().get("http://localhost:%d/q/health".formatted(server.getManagementPort()));
    }

    @Then("it answers, without a key")
    public void it_answers() {
        answer.then().statusCode(200).body("status", is("UP"));
    }
}
