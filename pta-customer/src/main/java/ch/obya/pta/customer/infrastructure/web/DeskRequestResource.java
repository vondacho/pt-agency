package ch.obya.pta.customer.infrastructure.web;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.entity.SubscriptionRequest;
import ch.obya.pta.customer.domain.repository.CustomerRepository;

/**
 * Subscription requests across customers, for the agency's back office: by default the ones waiting to be paid and
 * confirmed at the desk, oldest first. Internal API.
 */
@Produces({"application/json", "application/problem+json"})
@Path("/subscription-requests")
public class DeskRequestResource {

    /** A request with its customer. */
    public record DeskRequestDto(UUID id, UUID articleId, Instant requestedAt, String status, UUID subscription,
                                 UUID customerId, String firstName, String lastName, String email) {

        static DeskRequestDto from(Customer customer, SubscriptionRequest request) {
            var person = customer.state().person();
            var email = customer.state().emailAddress();
            return new DeskRequestDto(request.id().id(), request.articleId().id(), request.requestedAt(),
                    request.status().name(), request.subscription() == null ? null : request.subscription().id(),
                    customer.id().id(), person == null ? null : person.firstName().content(), person == null ? null : person.lastName().content(),
                    email == null ? null : email.address());
        }
    }

    @Inject
    CustomerRepository repository;

    /** @param status PENDING (default), CONFIRMED or CANCELLED */
    @GET
    public Uni<List<DeskRequestDto>> list(@RestQuery String status) {
        SubscriptionRequest.Status wanted;
        try {
            wanted = status == null || status.isBlank() ? SubscriptionRequest.Status.PENDING : SubscriptionRequest.Status.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown status: " + status);
        }
        return repository.findWithRequestsIn(wanted)
                .map(customers -> customers.stream()
                        .flatMap(c -> c.requests().stream().filter(r -> r.status() == wanted).map(r -> DeskRequestDto.from(c, r)))
                        .sorted(Comparator.comparing(DeskRequestDto::requestedAt))
                        .toList());
    }
}
