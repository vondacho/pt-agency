package ch.obya.pta.invoicing.infrastructure.web;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;

import ch.obya.pta.invoicing.infrastructure.external.StripeGatewayAccess;

import static ch.obya.pta.invoicing.Tenancy.LUISA;
import static ch.obya.pta.invoicing.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

/**
 * Stripe Connect, through the real service and database (Stripe, pta-tenant, pta-shopping and pta-customer stubbed):
 * Luisa's business connects its own Stripe account, Stripe tells when it takes payments, and her customers' payments are
 * then charged on it, in her currency, the platform taking its fee.
 */
@QuarkusTest
@ConnectWireMock
@TestProfile(ConnectFlowTest.WithFee.class)
class ConnectFlowTest {

    public static class WithFee implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("pta.payment.application-fee-percent", "5");
        }
    }

    static final String ACCOUNT = "acct_1LuisaTest";
    static final String WEBHOOK_SECRET = "whsec_test_dummy";

    WireMock wiremock;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        wiremock.register(get(urlPathEqualTo("/tenants/luisa-castaneda"))
                .willReturn(okJson("{\"id\":\"luisa-castaneda\",\"currency\":\"CHF\"}")));
        wiremock.register(get(urlPathEqualTo("/v1/accounts/" + ACCOUNT)).willReturn(okJson("""
                {"id":"%s","charges_enabled":false,"details_submitted":false,"payouts_enabled":false}""".formatted(ACCOUNT))));
    }

    private void notify(String payload) {
        var now = Instant.now().getEpochSecond();
        given().contentType("application/json")
                .header("Stripe-Signature", "t=%d,v1=%s".formatted(now, StripeGatewayAccess.sign(WEBHOOK_SECRET, now + "." + payload)))
                .body(payload).when().post("/webhooks/stripe").then().statusCode(200);
    }

    @Test
    void a_business_connects_its_stripe_account_and_is_then_paid_on_it() {
        // nothing connected: no online payment
        as(LUISA).when().get("/payments/account").then().statusCode(200)
                .body("mode", equalTo("NONE"), "account", nullValue(), "currency", equalTo("chf"));
        as(LUISA).when().get("/checkouts/availability").then().statusCode(200).body("available", equalTo(false));

        // onboarding: the account is created once, then Stripe's onboarding link
        wiremock.register(post(urlPathEqualTo("/v1/accounts")).willReturn(okJson("""
                {"id":"%s","charges_enabled":false,"details_submitted":false,"payouts_enabled":false}""".formatted(ACCOUNT))));
        wiremock.register(post(urlPathEqualTo("/v1/account_links"))
                .willReturn(okJson("{\"url\":\"https://connect.stripe.test/setup/s/abc\"}")));
        var onboarding = """
                {"email":"luisa@example.ch","country":"CH","returnUrl":"https://office.test/payments","refreshUrl":"https://office.test/payments?expired"}""";
        as(LUISA).contentType("application/json").body(onboarding).when().post("/payments/account/onboarding")
                .then().statusCode(200).body("url", equalTo("https://connect.stripe.test/setup/s/abc"));
        as(LUISA).contentType("application/json").body(onboarding).when().post("/payments/account/onboarding")
                .then().statusCode(200);
        wiremock.verifyThat(1, postRequestedFor(urlPathEqualTo("/v1/accounts"))
                .withHeader("Idempotency-Key", WireMock.equalTo("account-luisa-castaneda"))
                .withRequestBody(containing("type=standard")).withRequestBody(containing("country=CH")));
        wiremock.verifyThat(2, postRequestedFor(urlPathEqualTo("/v1/account_links"))
                .withRequestBody(containing("account=" + ACCOUNT)).withRequestBody(containing("type=account_onboarding")));
        as(LUISA).when().get("/payments/account").then().statusCode(200)
                .body("mode", equalTo("NONE"), "account", equalTo(ACCOUNT), "chargesEnabled", equalTo(false));

        // Stripe tells the account takes payments
        notify("""
                {"id":"evt_%s","type":"account.updated","account":"%s","data":{"object":{"id":"%s","charges_enabled":true,
                 "details_submitted":true,"payouts_enabled":true}}}""".formatted(UUID.randomUUID(), ACCOUNT, ACCOUNT));
        as(LUISA).when().get("/payments/account").then().statusCode(200)
                .body("mode", equalTo("CONNECTED"), "chargesEnabled", equalTo(true), "payoutsEnabled", equalTo(true));
        as(LUISA).when().get("/checkouts/availability").then().statusCode(200).body("available", equalTo(true));

        // a customer's payment: on Luisa's account, in CHF, 5% for the platform
        var customer = UUID.randomUUID();
        var card = UUID.randomUUID();
        wiremock.register(get(urlPathEqualTo("/articles/" + card)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"10-class card"},"validity":{"from":"%s"},"price":{"value":150.0},"profile":[{"name":"PASS"}]}"""
                .formatted(card, LocalDate.now().minusYears(1)))));
        wiremock.register(get(urlPathEqualTo("/customers/%s/purchases/eligibility".formatted(customer))).willReturn(okJson("{\"possible\":true}")));
        wiremock.register(get(urlPathEqualTo("/customers/" + customer)).willReturn(okJson("{\"email\":{\"address\":\"camille@example.test\"}}")));
        wiremock.register(post(urlPathEqualTo("/v1/checkout/sessions")).willReturn(okJson("""
                {"id":"cs_luisa","url":"https://checkout.stripe.test/c/pay/cs_luisa","status":"open","payment_status":"unpaid"}""")));
        as(LUISA).contentType("application/json").body("""
                        {"customer":"%s","article":"%s","startDate":"%s","successUrl":"https://luisa.test/ok?o={order}","cancelUrl":"https://luisa.test/no"}"""
                        .formatted(customer, card, LocalDate.now()))
                .when().post("/checkouts").then().statusCode(201).body("currency", equalTo("chf"), "amount", equalTo(15000));
        wiremock.verifyThat(postRequestedFor(urlPathEqualTo("/v1/checkout/sessions"))
                .withHeader("Stripe-Account", WireMock.equalTo(ACCOUNT))
                .withRequestBody(containing("currency%5D=chf"))
                .withRequestBody(containing("payment_intent_data%5Bapplication_fee_amount%5D=750")));
    }

    @Test
    void a_business_paid_on_the_platform_s_own_account_has_nothing_to_connect() {
        // francois-marques in the tests (pta.payment.own-account-business)
        as("francois-marques").when().get("/payments/account").then().statusCode(200).body("mode", equalTo("OWN_ACCOUNT"));
        as("francois-marques").contentType("application/json")
                .body("{\"returnUrl\":\"https://x.test/a\",\"refreshUrl\":\"https://x.test/b\"}")
                .when().post("/payments/account/onboarding").then().statusCode(409);
    }
}
