package ch.obya.pta.www.appointment;

import jakarta.inject.Inject;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.Problems;
import ch.obya.pta.www.auth.Participant;
import ch.obya.pta.www.booking.SessionView;

/** The signed-in participant books a service in a free slot of the coach, with a credit of their pass. */
@Path("/me/appointments")
@Produces(MediaType.APPLICATION_JSON)
public class MyAppointmentResource {

    @RestClient
    AppointmentClient appointments;

    @Inject
    Participant participant;

    @RestClient
    ch.obya.pta.www.pay.InvoicingClient invoicing;

    /** Public address of pta-www, where Stripe sends the participant back. */
    @org.eclipse.microprofile.config.inject.ConfigProperty(name = "pta.www.public-url")
    String publicUrl;

    /** @param checkoutUrl Stripe's page, where the participant pays */
    public record Started(java.util.UUID id, String checkoutUrl) {
    }

    /**
     * Pays for the session and books it: the slot is held for the participant, then they pay on Stripe's page
     * (in their {@code language}); once paid, the session is booked (pta-invoicing confirms the hold).
     */
    @POST
    @jakarta.ws.rs.Path("/checkout")
    @ResponseStatus(201)
    public Uni<Started> payAndBook(AppointmentResource.NewAppointment input, @org.jboss.resteasy.reactive.RestQuery String language,
                                   @HeaderParam(Participant.REQUEST_HEADER) String requestHeader) {
        var id = participant.requireLinked(requestHeader);
        if (input == null || input.service() == null || input.format() == null || !AppointmentResource.FORMATS.contains(input.format())
                || input.start() == null) {
            throw Problems.problem(400, "Please choose a service, where it takes place and a slot.");
        }
        var base = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
        return appointments.hold(new AppointmentClient.NewAppointment(input.service(), input.format(), input.start(), id,
                        input.people() == null ? 1 : input.people(), input.address(), input.postcode(), input.venue()))
                .onFailure().transform(AppointmentResource::refusal)
                .flatMap(held -> invoicing.checkoutAppointment(new ch.obya.pta.www.pay.InvoicingClient.NewAppointmentCheckout(
                                id, input.service(), input.format(), held.id(), held.day(),
                                base + "/shop/payment?order={order}", base + "/book?payment=cancelled", language))
                        .onFailure().call(f -> appointments.release(held.id(), id).onFailure().recoverWithNull())
                        .onFailure().transform(f -> Problems.relay(f, status -> null,
                                "Online payment is temporarily unavailable. You can still book with a pass.")))
                .map(order -> new Started(order.id(), order.checkoutUrl()));
    }

    /** Books the appointment for the signed-in participant, with a credit of their pass. */
    @POST
    @ResponseStatus(201)
    public Uni<SessionView> book(AppointmentResource.NewAppointment input, @HeaderParam(Participant.REQUEST_HEADER) String requestHeader) {
        var id = participant.requireLinked(requestHeader);
        if (input == null || input.service() == null || input.format() == null || !AppointmentResource.FORMATS.contains(input.format()) || input.start() == null) {
            throw Problems.problem(400, "Please choose a service, where it takes place and a slot.");
        }
        return appointments.book(new AppointmentClient.NewAppointment(input.service(), input.format(), input.start(), id,
                        input.people() == null ? 1 : input.people(), input.address(), input.postcode(), input.venue()))
                .onFailure().transform(AppointmentResource::refusal);
    }

}
