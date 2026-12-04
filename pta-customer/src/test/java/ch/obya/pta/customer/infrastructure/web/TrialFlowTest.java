package ch.obya.pta.customer.infrastructure.web;

import java.time.Duration;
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

/**
 * A business's trial (an article tagged TRIAL): a newcomer may buy it or ask for it at the desk, once; someone who
 * has already been a customer may not. pta-shopping stubbed by WireMock.
 */
@QuarkusTest
@ConnectWireMock
class TrialFlowTest {

    static final String LUISA = "luisa-castaneda";

    WireMock wiremock;

    @Inject
    CustomerRepository repository;

    @Inject
    Tenants tenants;

    private String article(String name, String... tags) {
        var id = UUID.randomUUID().toString();
        var profile = new StringBuilder();
        for (var t : tags) profile.append(profile.isEmpty() ? "" : ",").append("{\"name\":\"").append(t).append("\"}");
        wiremock.register(get(urlPathEqualTo("/articles/" + id)).willReturn(okJson("""
                {"id":{"id":"%s"},"name":{"content":"%s"},"profile":[%s],"quota":{"min":0,"max":1}}"""
                .formatted(id, name, profile))));
        return id;
    }

    private String newcomer() {
        var customer = Samples.oneCustomer.get();
        customer.modify().reconnect(new EmailAddress("new.%d@example.test".formatted(System.nanoTime())), null).done();
        tenants.run(TenantId.of(LUISA), () -> repository.save(customer)).await().atMost(Duration.ofSeconds(10));
        return customer.id().id().toString();
    }

    @Test
    void a_newcomer_tries_once_at_the_desk() {
        var trial = article("Cours d'essai", "PASS", "TRIAL", "ONE_MONTH");
        var customer = newcomer();
        as(LUISA).when().get("/customers/{id}/purchases/newcomer", customer).then().statusCode(200).body("newcomer", equalTo(true));
        as(LUISA).queryParam("article", trial).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(true));

        var request = as(LUISA).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(trial))
                .when().post("/customers/{id}/subscription-requests", customer).then().statusCode(201).extract().<String>path("id");
        as(LUISA).when().post("/customers/{id}/subscription-requests/{r}/confirmation", customer, request).then().statusCode(200);

        // now a customer: the trial is no longer theirs
        as(LUISA).when().get("/customers/{id}/purchases/newcomer", customer).then().statusCode(200).body("newcomer", equalTo(false));
        as(LUISA).queryParam("article", trial).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(false), "reason", equalTo("TRIAL_TAKEN"));
        as(LUISA).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(trial))
                .when().post("/customers/{id}/subscription-requests", customer)
                .then().statusCode(409).body("detail", equalTo("Cours d'essai is for newcomers, to try: you have already been a customer."));
    }

    @Test
    void a_customer_who_bought_a_card_may_not_try() {
        var trial = article("Cours d'essai", "PASS", "TRIAL", "ONE_MONTH");
        var card = article("Carte 10 cours", "PASS", "ONE_YEAR");
        var customer = newcomer();
        as(LUISA).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(card))
                .when().put("/customers/{id}/purchases/{payment}", customer, UUID.randomUUID().toString()).then().statusCode(200);
        as(LUISA).queryParam("article", trial).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(false), "reason", equalTo("TRIAL_TAKEN"));
        // any other article: as before
        as(LUISA).queryParam("article", card).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(false), "reason", equalTo("OVERLAP"));
    }
}
