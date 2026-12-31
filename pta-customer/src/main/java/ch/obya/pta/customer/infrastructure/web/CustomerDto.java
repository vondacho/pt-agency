package ch.obya.pta.customer.infrastructure.web;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.customer.domain.aggregate.Customer;
import ch.obya.pta.customer.domain.vo.*;

@lombok.Builder(builderClassName = "Builder", toBuilder = true)
public record CustomerDto(
        CustomerId id,
        String salutation,
        Name firstName,
        Name lastName,
        Person.Birth birth,
        Person.Gender gender,
        PhysicalAddress delivery,
        PhysicalAddress billing,
        EmailAddress email,
        PhoneNumber phone,
        String notes,
        /* the one they use on the business's site, told there; of no effect when written here */
        String language,
        Closing closing) {

    /**
     * Their account is closed; absent while it is open, and of no effect when written.
     *
     * @param erased who they were is not known any more: neither name nor anything else about them; absent until then
     */
    public record Closing(java.time.Instant at, ch.obya.pta.customer.domain.vo.Closure.By by, Boolean erased) {
    }

    public static CustomerDto from(Customer customer) {
        var state = customer.state();
        var person = state.person();
        return CustomerDto.builder()
                .id(customer.id())
                .salutation(person == null ? null : person.salutation())
                .firstName(person == null ? null : person.firstName())
                .lastName(person == null ? null : person.lastName())
                .birth(person == null ? null : person.birth())
                .gender(person == null ? null : person.gender())
                .delivery(state.deliveryAddress())
                .billing(state.billingAddress())
                .email(state.emailAddress())
                .phone(state.phoneNumber())
                .notes(state.notes())
                .language(state.language())
                .closing(customer.closed() ? new Closing(customer.closure().at(), customer.closure().by(), customer.erased() ? true : null) : null).build();
    }
}
