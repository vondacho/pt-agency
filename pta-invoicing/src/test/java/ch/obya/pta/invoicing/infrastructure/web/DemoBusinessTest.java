package ch.obya.pta.invoicing.infrastructure.web;

import static ch.obya.pta.invoicing.Tenancy.FRANCOIS;
import static ch.obya.pta.invoicing.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;

/** A demo business (pta-tenant's {@code demo}) takes no online payment: nothing to connect, nothing to check out, no pack bought. */
@QuarkusTest
@ConnectWireMock
class DemoBusinessTest {

    static final String DEMO = "demo-gym";
    static final String DEMO_BUYER = "demo-dance-school";

    WireMock wiremock;

    @BeforeEach
    void stubs() {
        wiremock.resetMappings();
        wiremock.resetRequests();
        wiremock.register(get(urlPathEqualTo("/tenants/" + DEMO))
                .willReturn(okJson("{\"id\":\"%s\",\"currency\":\"CHF\",\"demo\":true}".formatted(DEMO))));
        wiremock.register(get(urlPathEqualTo("/tenants/" + DEMO_BUYER))
                .willReturn(okJson("{\"id\":\"%s\",\"currency\":\"CHF\",\"demo\":true}".formatted(DEMO_BUYER))));
        wiremock.register(get(urlPathEqualTo("/tenants/" + FRANCOIS))
                .willReturn(okJson("{\"id\":\"%s\",\"currency\":\"CHF\"}".formatted(FRANCOIS))));
    }

    @Test
    void a_demo_business_says_so_and_connects_nothing() {
        as(DEMO).when().get("/payments/account").then().statusCode(200)
                .body("mode", equalTo("NONE"), "demo", equalTo(true));
        as(DEMO).when().get("/checkouts/availability").then().statusCode(200).body("available", equalTo(false));
        as(DEMO).contentType("application/json").body("""
                {"email":"owner@example.com","country":"CH","returnUrl":"https://office.test/payments","refreshUrl":"https://office.test/payments"}""")
                .when().post("/payments/account/onboarding")
                .then().statusCode(409).body("code", equalTo("DemoBusiness"), "detail", containsString("demo business"));
        wiremock.verifyThat(0, postRequestedFor(anyUrl()));
    }

    @Test
    void a_demo_business_has_no_checkout() {
        as(DEMO).contentType("application/json").body("""
                        {"customer":"%s","article":"%s","startDate":"%s","successUrl":"https://demo.test/ok","cancelUrl":"https://demo.test/no"}"""
                        .formatted(UUID.randomUUID(), UUID.randomUUID(), LocalDate.now()))
                .when().post("/checkouts").then().statusCode(409).body("code", equalTo("DemoBusiness"));
        wiremock.verifyThat(0, postRequestedFor(anyUrl()));
    }

    @Test
    void a_demo_business_buys_no_pack_from_another() {
        as(FRANCOIS).contentType("application/json").body("""
                        {"buyer":"%s","pack":"%s","email":"owner@example.com","successUrl":"https://office.test/m","cancelUrl":"https://office.test/m"}"""
                        .formatted(DEMO_BUYER, UUID.randomUUID()))
                .when().post("/checkouts/licences").then().statusCode(409).body("code", equalTo("DemoBusiness"),
                        "detail", containsString(DEMO_BUYER));
        wiremock.verifyThat(0, postRequestedFor(anyUrl()));
    }
}
