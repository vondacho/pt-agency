package ch.obya.pta.callers;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import ch.obya.pta.common.caller.CallerKeys;
import ch.obya.pta.common.tenant.TenantContext;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

/** Whoever calls the service, with their key or without. */
public class CallerSteps {

    static final CallerKeys KEYS = new CallerKeys(KnownCallersTest.MAIN_KEY);

    static RequestSpecification by(String caller) {
        return given().header(CallerKeys.CALLER, caller).header(CallerKeys.KEY, KEYS.of(caller));
    }

    private static final String ANSWERS = "/customers/20000000-0000-0000-0000-00000000000a/anamnesis";
    private Response answer;

    private static RequestSpecification for_fabien(RequestSpecification call) {
        return call.header(TenantContext.HEADER, "fabien-gerard");
    }

    @When("the customers' portal asks for Alice's health answers")
    public void the_site_asks() {
        answer = for_fabien(by("pta-customers-portal")).get(ANSWERS);
    }

    /** With what she answered, or that she did not yet. */
    @Then("it is answered")
    public void it_is_answered() {
        answer.then().statusCode(anyOf(is(200), is(204), is(404)));
    }

    @When("a call for Alice's health answers comes without a caller's key")
    public void without_a_key() {
        answer = for_fabien(given()).get(ANSWERS);
    }

    @When("the back office asks for Alice's health answers")
    public void the_back_office_asks() {
        answer = for_fabien(by("pta-backoffice-portal")).get(ANSWERS);
    }

    @Then("it is refused, and nothing of them is told")
    public void nothing_is_told() {
        answer.then().statusCode(anyOf(is(401), is(403))).body(containsString("caller"));
    }
}
