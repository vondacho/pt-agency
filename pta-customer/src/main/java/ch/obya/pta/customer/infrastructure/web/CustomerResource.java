package ch.obya.pta.customer.infrastructure.web;

import ch.obya.pta.common.domain.util.Problem;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.customer.application.CustomerService;
import ch.obya.pta.customer.domain.repository.CustomerRepository;
import ch.obya.pta.customer.domain.vo.*;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;
import ch.obya.pta.common.infrastructure.web.HttpProblem;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Produces(MediaType.APPLICATION_JSON)
@Path("/customers")
public class CustomerResource {

    @Inject
    CustomerService service;
    @Inject
    CustomerRepository repository;

    @ResponseStatus(201)
    @APIResponseSchema(value = CustomerId.class, responseCode = "201", responseDescription = "Created")
    @POST
    public Uni<CustomerId> create(CustomerDto input) {
        return service.create(
                new Person(
                    input.salutation(),
                    input.firstName(),
                    input.lastName(),
                    input.birth(),
                    input.gender()
                ),
                input.delivery(),
                input.billing(),
                input.email(),
                input.phone(),
                input.notes())
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    @ResponseStatus(204)
    @PUT
    @Path("/{id}")
    public Uni<Void> replace(@RestPath CustomerId id, CustomerDto input) {
        return service.modify(id, customer -> customer
            .rename(input.firstName(), input.lastName())
            .redefine(input.birth(), input.gender())
            .reconnect(input.email(), input.phone())
            .relocate(input.delivery(), input.billing())
            .annotate(input.notes()))
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    @ResponseStatus(204)
    @PATCH
    @Path("/{id}")
    public Uni<Void> update(@RestPath CustomerId id,
                            @RestQuery Name firstname, @RestQuery Name lastname,
                            @RestQuery Person.Birth birth, @RestQuery Person.Gender gender,
                            @RestQuery EmailAddress email, @RestQuery PhoneNumber phone,
                            @RestQuery PhysicalAddress delivery, @RestQuery PhysicalAddress billing,
                            @RestQuery String notes) {

        return service.modify(id, customer -> {
            if (firstname != null || lastname != null) customer.rename(firstname, lastname);
            if (birth != null || gender != null) customer.redefine(birth, gender);
            if (email != null || phone != null) customer.reconnect(email, phone);
            if (delivery != null || billing != null) customer.relocate(delivery, billing);
            if (notes != null) customer.annotate(notes);
        }).onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    @ResponseStatus(204)
    @PATCH
    @Path("/{id}/naming")
    public Uni<Void> rename(@RestPath CustomerId id, @RestQuery Name firstname, @RestQuery Name lastname) {
        return service.modify(id, customer -> customer.rename(firstname, lastname))
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    @ResponseStatus(204)
    @PATCH
    @Path("/{id}/definition")
    public Uni<Void> redefine(@RestPath CustomerId id, @RestQuery Person.Birth birth, @RestQuery Person.Gender gender) {
        return service.modify(id, customer -> customer.redefine(birth, gender))
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    @ResponseStatus(204)
    @PATCH
    @Path("/{id}/connection")
    public Uni<Void> reconnect(@RestPath CustomerId id, @RestQuery EmailAddress email, @RestQuery PhoneNumber phone) {
        return service.modify(id, customer -> customer.reconnect(email, phone))
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    @ResponseStatus(204)
    @PATCH
    @Path("/{id}/location")
    public Uni<Void> relocate(@RestPath CustomerId id, @RestQuery PhysicalAddress delivery, @RestQuery PhysicalAddress billing) {
        return service.modify(id, customer -> customer.relocate(delivery, billing))
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    /** @param language fr, en, es, pt or de */
    public record LanguageInput(String language) {
    }

    /** The language the client uses on the business's site: its e-mails to them are in it. */
    @ResponseStatus(204)
    @PUT
    @Path("/{id}/language")
    @Consumes(MediaType.APPLICATION_JSON)
    @APIResponse(responseCode = "204", description = "Known")
    @APIResponse(responseCode = "404", description = "No such client",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Void> speak(@RestPath CustomerId id, LanguageInput input) {
        return service.speaks(id, input == null ? null : input.language());
    }

    @GET
    @Path("/{id}")
    public Uni<CustomerDto> get(@RestPath CustomerId id) {
        return service.findOne(id)
                .onFailure().transform(f -> HttpProblem.notFound(f.getMessage()))
                .map(CustomerDto::from);
    }

    @GET
    public Uni<List<CustomerDto>> search(@RestQuery List<String> firstname,
                                         @RestQuery List<String> lastname,
                                         @RestQuery List<String> birth,
                                         @RestQuery List<String> gender,
                                         @RestQuery List<String> email,
                                         @RestQuery List<String> phone) {

        Map<String, List<AttributeFilter>> criteria = new HashMap<>();
        if (!firstname.isEmpty()) criteria.put("firstName", AttributeFilter.from(firstname, Name::new));
        if (!lastname.isEmpty()) criteria.put("lastName", AttributeFilter.from(lastname, Name::new));
        if (!birth.isEmpty()) criteria.put("birth", AttributeFilter.from(birth, Person.Birth::fromISO));
        if (!gender.isEmpty()) criteria.put("gender", AttributeFilter.from(gender, Person.Gender::valueOf));
        if (!email.isEmpty()) criteria.put("email", AttributeFilter.from(email, EmailAddress::new));
        if (!phone.isEmpty()) criteria.put("phone", AttributeFilter.from(phone, PhoneNumber::new));

        return repository.findByCriteria(criteria)
                .map(l -> l.stream().map(CustomerDto::from).toList())
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    @GET
    @Path("/{id}/subscriptions")
    @APIResponse(responseCode = "200", description = "OK",
            content = @Content(mediaType = "application/json", schema = @Schema(type = SchemaType.ARRAY, implementation = SubscriptionDto.class)))
    @APIResponse(responseCode = "404", description = "No such client",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "409", description = "On a day: their account is closed",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Multi<SubscriptionDto> validSubscriptionsOf(@RestPath CustomerId id, @RestQuery LocalDate at) {
        return service.findOne(id)
                .onFailure().transform(f -> HttpProblem.notFound(f.getMessage()))
                // on a day: those that can be used then
                .onItem().transformToMulti(s -> Multi.createFrom().iterable((at == null ? s : s.open()).subscriptionsAt(at)))
                .map(SubscriptionDto::from)
                // keep the 404 of an unknown customer, and what a closed account answers; anything else is a bad request
                .onFailure(f -> !(f instanceof HttpProblem || f instanceof Problem.Exception))
                .transform(t -> HttpProblem.badRequest(t.getMessage()));
    }

    /**
     * Pays for a booked session (pta-booking's id) with the subscription: one credit of a limited one, 409 when none
     * is left. Idempotent: the same session is paid once.
     */
    @ResponseStatus(204)
    @PUT
    @Path("/{id}/subscriptions/{subscription}/charges/{session}")
    public Uni<Void> charge(@RestPath CustomerId id, @RestPath java.util.UUID subscription, @RestPath String session) {
        return service.chargeFor(id, new SubscriptionId(subscription), session).replaceWithVoid();
    }

    /** Gives back what a cancelled session cost. Idempotent. */
    @ResponseStatus(204)
    @DELETE
    @Path("/{id}/subscriptions/{subscription}/charges/{session}")
    public Uni<Void> refund(@RestPath CustomerId id, @RestPath java.util.UUID subscription, @RestPath String session) {
        return service.refundFor(id, new SubscriptionId(subscription), session).replaceWithVoid();
    }

    @ResponseStatus(204)
    @DELETE
    @Path("/{id}")
    public Uni<Void> remove(@RestPath CustomerId id, @RestQuery Boolean force) {
        return service.remove(id, force != null && force)
                .onFailure().transform(t -> HttpProblem.badRequest(t.getMessage()));
    }
}
