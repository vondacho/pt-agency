package ch.obya.pta.customer.infrastructure.web;

import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import com.github.tomakehurst.wiremock.client.WireMock;

import io.quarkiverse.wiremock.devservice.ConnectWireMock;
import io.quarkus.test.junit.QuarkusTest;

import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.EmailAddress;

import static ch.obya.pta.customer.Tenancy.as;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

/** A free pass for one session, given by the business and valid one month. pta-shopping stubbed by WireMock. */
@QuarkusTest
@ConnectWireMock
class FreePassFlowTest {

    static final String LUISA = "luisa-castaneda";

    WireMock wiremock;

    @Inject
    CustomerRepository repository;

    @Inject
    Tenants tenants;

    private String article(String name, String tag) {
        var id = UUID.randomUUID().toString();
        wiremock.register(get(urlPathEqualTo("/articles/" + id)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"%s"},"profile":[{"name":"%s"}]}""".formatted(id, name, tag))));
        return id;
    }

    private String customer() {
        var customer = Samples.oneCustomer.get();
        customer.modify().reconnect(new EmailAddress("free.%d@example.test".formatted(System.nanoTime())), null).done();
        tenants.run(TenantId.of(LUISA), () -> repository.save(customer)).await().atMost(Duration.ofSeconds(10));
        return customer.id().id().toString();
    }

    private io.restassured.response.ValidatableResponse offer(String customer, String article) {
        return as(LUISA).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(article))
                .when().post("/customers/{id}/free-passes", customer).then();
    }

    @Test
    void one_session_within_a_month_then_no_more() {
        var zumba = article("Zumba", "SESSION");
        var customer = customer();
        var today = LocalDate.now();
        var pass = offer(customer, zumba).statusCode(201)
                .body("offered", equalTo(true), "credits", equalTo(1), "quota.max", equalTo(1),
                        "validity.from", equalTo(today.toString()),
                        "validity.to", equalTo(today.plusMonths(1).minusDays(1).toString()))
                .extract().<String>path("id.id");

        // stored, and given once at a time
        as(LUISA).when().get("/customers/{id}/subscriptions", customer).then().statusCode(200)
                .body("$", hasSize(1), "[0].offered", equalTo(true), "[0].articleId.id", equalTo(zumba));
        offer(customer, zumba).statusCode(409).body("code", equalTo("FreePassAlreadyHeld"));

        as(LUISA).when().put("/customers/{id}/subscriptions/{s}/charges/one", customer, pass).then().statusCode(204);
        as(LUISA).when().put("/customers/{id}/subscriptions/{s}/charges/two", customer, pass).then().statusCode(409)
                .body("code", equalTo("SubscriptionWithoutCredit"));
        // a cancelled booking gives it back
        as(LUISA).when().delete("/customers/{id}/subscriptions/{s}/charges/one", customer, pass).then().statusCode(204);
        as(LUISA).when().put("/customers/{id}/subscriptions/{s}/charges/two", customer, pass).then().statusCode(204);
        // used: another may be given
        offer(customer, zumba).statusCode(201);
    }

    @Test
    void leaves_the_trial_to_a_newcomer() {
        var customer = customer();
        offer(customer, article("Zumba", "SESSION")).statusCode(201);
        as(LUISA).when().get("/customers/{id}/purchases/newcomer", customer).then().statusCode(200).body("newcomer", equalTo(true));
    }

    @Test
    void is_for_a_session_of_a_known_customer_only() {
        offer(customer(), article("Carte 10 cours", "PASS")).statusCode(422).body("code", equalTo("NotASession"));
        offer(UUID.randomUUID().toString(), article("Zumba", "SESSION")).statusCode(404);
        as(LUISA).contentType("application/json").body("{}").when().post("/customers/{id}/free-passes", customer()).then().statusCode(400);
    }
}
