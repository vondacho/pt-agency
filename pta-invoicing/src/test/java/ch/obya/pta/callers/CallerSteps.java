package ch.obya.pta.callers;

import java.time.Instant;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.caller.CallerKeys;
import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;

/** Whoever calls the service, with their key or without. */
public class CallerSteps {

    static final CallerKeys KEYS = new CallerKeys(KnownCallersTest.MAIN_KEY);

    static RequestSpecification by(String caller) {
        return given().header(CallerKeys.CALLER, caller).header(CallerKeys.KEY, KEYS.of(caller));
    }

    private Response answer;

    @When("Stripe tells of something, with its signature")
    public void stripe_tells() {
        var told = "{\"id\":\"evt_callers\",\"object\":\"event\",\"type\":\"payout.paid\",\"data\":{\"object\":{}}}";
        long now = Instant.now().getEpochSecond();
        answer = given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign("whsec_test_dummy", now + "." + told)))
                .body(told).post("/webhooks/stripe");
    }

    @Then("it is heard, without a caller's key")
    public void it_is_heard() {
        answer.then().statusCode(200).body("received", is(true));
    }

    @When("somebody else tells of something, as if they were Stripe")
    public void somebody_else_tells() {
        answer = given().contentType("application/json").header("Stripe-Signature", "t=1,v1=00").body("{}").post("/webhooks/stripe");
    }

    @Then("it is not believed")
    public void it_is_not_believed() {
        answer.then().statusCode(400);
    }

    @When("the console asks for the fees of every business")
    public void the_console_asks() {
        answer = by("pta-admin-portal").get("/platform/fees");
    }

    @Then("it gets them")
    public void it_gets_them() {
        answer.then().statusCode(200);
    }

    @When("the back office asks for the fees of every business")
    public void the_back_office_asks() {
        answer = by("pta-backoffice-portal").get("/platform/fees");
    }

    @Then("it is refused")
    public void it_is_refused() {
        answer.then().statusCode(403);
    }
}
