package ch.obya.pta.backoffice;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.security.oidc.Claim;
import io.quarkus.test.security.oidc.OidcSecurity;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/** The business's online payments: its Stripe account's state, and the way to Stripe's onboarding. */
@QuarkusTest
@ConnectWireMock
@TestSecurity(user = "francois", roles = {"staff", "owner"})
@OidcSecurity(claims = @Claim(key = "email", value = "francois@example.ch"))
class PaymentsResourceTest {

    WireMock wiremock;

    @BeforeEach
    void reset() {
        wiremock.resetMappings();
        wiremock.resetRequests();
    }

    @Test
    void the_account_s_state() {
        wiremock.register(get(urlPathEqualTo("/payments/account")).willReturn(okJson("""
                {"mode":"NONE","account":"acct_1","chargesEnabled":false,"detailsSubmitted":true,"payoutsEnabled":false,"currency":"eur"}""")));
        given().when().get("/api/payments").then().statusCode(200)
                .body("mode", equalTo("NONE"), "detailsSubmitted", equalTo(true), "currency", equalTo("eur"));
    }

    @Test
    void stripe_s_onboarding_comes_back_to_the_payments_page() {
        wiremock.register(post(urlPathEqualTo("/payments/account/onboarding"))
                .willReturn(okJson("{\"url\":\"https://connect.stripe.test/setup/s/x\"}")));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{\"country\":\"PT\"}")
                .when().post("/api/payments/onboarding").then().statusCode(200)
                .body("url", equalTo("https://connect.stripe.test/setup/s/x"));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/payments/account/onboarding")).withRequestBody(equalToJson("""
                {"email":"francois@example.ch","country":"PT","returnUrl":"https://office.test/payments?from=stripe",
                 "refreshUrl":"https://office.test/payments?expired=1"}""")));
    }

    @Test
    void why_it_cannot_be_set_up() {
        wiremock.register(post(urlPathEqualTo("/payments/account/onboarding")).willReturn(aResponse().withStatus(409)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":409,\"detail\":\"Payments of francois-marques go to the platform's own Stripe account: there is nothing to connect.\"}")));
        given().header("X-PTA-Request", "1").contentType("application/json").body("{}")
                .when().post("/api/payments/onboarding").then().statusCode(409)
                .body("detail", org.hamcrest.Matchers.containsString("nothing to connect"));
    }

    @Test
    @TestSecurity(user = "dana", roles = "staff")
    void only_the_owner_sets_up_where_the_money_goes() {
        wiremock.register(get(urlPathEqualTo("/payments/account")).willReturn(okJson("{\"mode\":\"NONE\"}")));
        given().when().get("/api/payments").then().statusCode(200);
        given().header("X-PTA-Request", "1").contentType("application/json").body("{}")
                .when().post("/api/payments/onboarding").then().statusCode(403);
        wiremock.verifyThat(0, postRequestedFor(urlPathEqualTo("/payments/account/onboarding")));
    }
}
