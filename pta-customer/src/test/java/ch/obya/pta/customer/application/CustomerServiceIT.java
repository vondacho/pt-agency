package ch.obya.pta.customer.application;

import java.time.Duration;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.application.EventPublisher;
import ch.obya.pta.customer.domain.event.CustomerCreated;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.util.Samples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Creating a customer through the service, with the real repository (the storage from Dev Services). */
@QuarkusTest
public class CustomerServiceIT {

    static final Duration TIMEOUT = Duration.ofSeconds(10);

    @InjectMock
    EventPublisher eventPublisher;
    @Inject
    CustomerService customerService;
    @Inject
    CustomerRepository repository;
    @Inject
    ch.obya.pta.common.tenant.Tenants tenants;

    private <T> Uni<T> asFrancois(java.util.function.Supplier<Uni<T>> work) {
        return tenants.run(ch.obya.pta.common.tenant.TenantId.of("francois-marques"), work);
    }

    @Test
    void create_customer_should_persist_and_publish_and_return_expected_id() {
        var example = Samples.oneCustomer.get().state();
        when(eventPublisher.publish(anyCollection())).thenReturn(Uni.createFrom().voidItem());

        var id = asFrancois(() -> customerService.create(
                example.person(),
                example.deliveryAddress(),
                example.billingAddress(),
                example.emailAddress(),
                example.phoneNumber(),
                example.notes())).await().atMost(TIMEOUT);

        assertThat(id).isNotNull();
        var saved = asFrancois(() -> repository.findOne(id)).await().atMost(TIMEOUT);
        assertThat(saved).isNotNull();
        assertThat(saved.state().person().lastName()).isEqualTo(example.person().lastName());
        assertThat(saved.state().emailAddress()).isEqualTo(example.emailAddress());
        verify(eventPublisher).publish(argThat(events -> events.stream().anyMatch(CustomerCreated.class::isInstance)));
    }
}
