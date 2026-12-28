package ch.obya.pta.customer.infrastructure.web;

import java.time.Duration;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;

import ch.obya.pta.acceptance.MicrocksResource;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.EmailAddress;

import static ch.obya.pta.customer.Articles.LUCIAS_CARD;
import static ch.obya.pta.customer.Articles.TRIAL_CLASS;
import static ch.obya.pta.customer.Tenancy.as;
import static org.hamcrest.Matchers.equalTo;

/**
 * A business's trial (an article tagged TRIAL): a newcomer may buy it or ask for it at the desk, once; someone who
 * has already been a customer may not. pta-shopping played by Microcks from its examples.
 */
@QuarkusTest
@QuarkusTestResource(MicrocksResource.class)
class TrialFlowTest {

    static final String LUCIA = "lucia-nunez";

    @Inject
    CustomerRepository repository;

    @Inject
    Tenants tenants;

    private String newcomer() {
        var customer = Samples.oneCustomer.get();
        customer.modify().reconnect(new EmailAddress("new.%d@example.test".formatted(System.nanoTime())), null).done();
        tenants.run(TenantId.of(LUCIA), () -> repository.save(customer)).await().atMost(Duration.ofSeconds(10));
        return customer.id().id().toString();
    }

    @Test
    void a_newcomer_tries_once_at_the_desk() {
        var trial = TRIAL_CLASS;
        var customer = newcomer();
        as(LUCIA).when().get("/customers/{id}/purchases/newcomer", customer).then().statusCode(200).body("newcomer", equalTo(true));
        as(LUCIA).queryParam("article", trial).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(true));

        var request = as(LUCIA).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(trial))
                .when().post("/customers/{id}/subscription-requests", customer).then().statusCode(201).extract().<String>path("id");
        as(LUCIA).when().post("/customers/{id}/subscription-requests/{r}/confirmation", customer, request).then().statusCode(200);

        // now a customer: the trial is no longer theirs
        as(LUCIA).when().get("/customers/{id}/purchases/newcomer", customer).then().statusCode(200).body("newcomer", equalTo(false));
        as(LUCIA).queryParam("article", trial).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(false), "reason", equalTo("TRIAL_TAKEN"));
        as(LUCIA).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(trial))
                .when().post("/customers/{id}/subscription-requests", customer)
                .then().statusCode(409).body("detail", equalTo("Cours d'essai is for newcomers, to try: you have already been a customer."));
    }

    @Test
    void a_customer_who_bought_a_card_may_not_try() {
        var trial = TRIAL_CLASS;
        var card = LUCIAS_CARD;
        var customer = newcomer();
        as(LUCIA).contentType("application/json").body("{\"articleId\":\"%s\"}".formatted(card))
                .when().put("/customers/{id}/purchases/{payment}", customer, UUID.randomUUID().toString()).then().statusCode(200);
        as(LUCIA).queryParam("article", trial).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(false), "reason", equalTo("TRIAL_TAKEN"));
        // any other article: as before
        as(LUCIA).queryParam("article", card).when().get("/customers/{id}/purchases/eligibility", customer)
                .then().statusCode(200).body("possible", equalTo(false), "reason", equalTo("OVERLAP"));
    }
}
