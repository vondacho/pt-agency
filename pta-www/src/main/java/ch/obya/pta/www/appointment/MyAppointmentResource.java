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
