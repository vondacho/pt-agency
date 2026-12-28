package ch.obya.pta.customer.infrastructure.data;

import ch.obya.pta.customer.domain.repository.CustomerRepository;
import java.util.UUID;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.smallrye.mutiny.Uni;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import io.quarkus.test.vertx.UniAsserter;

import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.util.Samples;
import ch.obya.pta.customer.domain.vo.CustomerId;
import ch.obya.pta.customer.domain.vo.EmailAddress;

import static org.assertj.core.api.Assertions.assertThat;

/** The storage built (PostgreSQL; MongoDB with the Maven profile mongodb): the same behaviour. */
@QuarkusTest
class CustomerRepositoryAdapterTest {

    static final CustomerId ALICE = new CustomerId(UUID.fromString("20000000-0000-0000-0000-00000000000a"));

    @Inject
    CustomerRepository repository;

    @Inject
    ch.obya.pta.common.tenant.Tenants tenants;

    private <T> io.smallrye.mutiny.Uni<T> asFrancois(java.util.function.Supplier<io.smallrye.mutiny.Uni<T>> work) {
        return tenants.run(ch.obya.pta.common.tenant.TenantId.of(DevSeed.FRANCOIS), work);
    }

    /** Samples share one e-mail address; make each saved customer distinct. */
    private static Customer distinct(Customer customer) {
        customer.modify().reconnect(new EmailAddress("john.%d@doe.ch".formatted(System.nanoTime())), null).done();
        return customer;
    }

    @RunOnVertxContext
    @Test
    void saved_customer_should_be_found_with_its_state_and_subscriptions(UniAsserter asserter) {
        var customer = distinct(Samples.oneCustomerWithOneYearSubscription.get());

        asserter.assertThat(
                () -> asFrancois(() -> repository.save(customer).flatMap(repository::findOne)),
                found -> {
                    assertThat(found.id()).isEqualTo(customer.id());
                    assertThat(found.state()).isEqualTo(customer.state());
                    assertThat(found.domainEvents()).isEmpty();
                    assertThat(found.subscriptions())
                            .extracting(Subscription::id, Subscription::articleId, s -> s.state())
                            .containsExactlyElementsOf(customer.subscriptions().stream()
                                    .map(s -> org.assertj.core.groups.Tuple.tuple(s.id(), s.articleId(), s.state()))
                                    .toList());
                });
    }

    @RunOnVertxContext
    @Test
    void updating_the_state_should_keep_the_subscriptions(UniAsserter asserter) {
        var customer = distinct(Samples.oneCustomerWithOneYearSubscription.get());

        asserter.execute(() -> asFrancois(() -> repository.save(customer)));
        asserter.execute(() -> customer.modify().annotate("updated notes").done());
        asserter.assertThat(
                () -> asFrancois(() -> repository.save(customer.id(), customer.state()).flatMap(repository::findOne)),
                found -> assertThat(found.subscriptions()).hasSize(1));
    }

    @RunOnVertxContext
    @Test
    void saving_a_customer_again_should_keep_and_extend_its_subscriptions(UniAsserter asserter) {
        var customer = distinct(Samples.oneCustomerWithOneYearSubscription.get());
        var another = new Subscription(
                new ch.obya.pta.common.domain.vo.Validity(java.time.LocalDate.now(), null), null, 0,
                ch.obya.pta.customer.domain.vo.ArticleId.create());

        asserter.execute(() -> asFrancois(() -> repository.save(customer)));
        // regression: re-saving used to re-insert the existing subscription rows before deleting them
        asserter.execute(() -> asFrancois(() -> repository.save(customer)));
        asserter.execute(() -> customer.add(another));
        asserter.assertThat(
                () -> asFrancois(() -> repository.save(customer).flatMap(repository::findOne)),
                found -> assertThat(found.subscriptions()).extracting(Subscription::id)
                        .containsExactlyInAnyOrderElementsOf(customer.subscriptions().stream().map(Subscription::id).toList()));
    }

    @RunOnVertxContext
    @Test
    void changes_made_at_the_same_moment_should_all_be_kept(UniAsserter asserter) {
        var customer = distinct(Samples.oneCustomer.get());
        asserter.execute(() -> asFrancois(() -> repository.save(customer)));
        asserter.execute(() -> asFrancois(() -> Uni.join().all(
                repository.change(customer.id(), c -> c.request(ch.obya.pta.customer.domain.vo.ArticleId.create())),
                repository.change(customer.id(), c -> c.request(ch.obya.pta.customer.domain.vo.ArticleId.create())),
                repository.change(customer.id(), c -> {
                    c.modify().annotate("knee").done();
                    return c;
                })).andFailFast()));
        asserter.assertThat(() -> asFrancois(() -> repository.findOne(customer.id())), found -> {
            assertThat(found.requests()).hasSize(2);
            assertThat(found.state().notes()).isEqualTo("knee");
        });
    }

    @RunOnVertxContext
    @Test
    void removed_customer_should_no_longer_be_found_with_its_subscriptions(UniAsserter asserter) {
        var customer = distinct(Samples.oneCustomerWithOneYearSubscription.get());

        asserter.execute(() -> asFrancois(() -> repository.save(customer)));
        asserter.execute(() -> asFrancois(() -> repository.remove(customer.id())));
        asserter.assertThat(() -> asFrancois(() -> repository.findOne(customer.id())), found -> assertThat(found).isNull());
    }

    @RunOnVertxContext
    @Test
    void seeded_customer_should_hold_an_unlimited_pass(UniAsserter asserter) {
        asserter.assertThat(
                () -> asFrancois(() -> repository.findOne(ALICE)),
                alice -> {
                    assertThat(alice.state().emailAddress().address()).isEqualTo("alice@example.ch");
                    assertThat(alice.subscriptions()).singleElement()
                            .satisfies(s -> assertThat(s.articleId().id()).hasToString("50000000-0000-0000-0000-000000000001"));
                });
    }

    @RunOnVertxContext
    @Test
    void customers_should_be_found_by_their_attributes(UniAsserter asserter) {
        asserter.assertThat(
                () -> asFrancois(() -> repository.findByCriteria(java.util.Map.of(
                        "lastName", java.util.List.of(ch.obya.pta.common.util.search.AttributeFilter.like(new ch.obya.pta.common.domain.vo.Name("Mart%"))),
                        "birth", java.util.List.of(ch.obya.pta.common.util.search.AttributeFilter.equal(
                                new ch.obya.pta.customer.domain.vo.Person.Birth(java.time.LocalDate.of(1990, 4, 12)))),
                        "gender", java.util.List.of(ch.obya.pta.common.util.search.AttributeFilter.equal(
                                ch.obya.pta.customer.domain.vo.Person.Gender.FEMALE))))),
                found -> assertThat(found).extracting(Customer::id).containsExactly(ALICE));
    }

    @RunOnVertxContext
    @Test
    void unknown_customer_should_not_be_found(UniAsserter asserter) {
        asserter.assertThat(() -> asFrancois(() -> repository.findOne(CustomerId.create())), found -> assertThat(found).isNull());
    }
}
