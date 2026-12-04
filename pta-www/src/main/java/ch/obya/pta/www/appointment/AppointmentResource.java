package ch.obya.pta.www.appointment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.Problems;
import ch.obya.pta.www.auth.Participant;
import ch.obya.pta.www.booking.SessionView;
import ch.obya.pta.www.shop.ShoppingClient;

/**
 * Personal training in a free slot of the coach: the services, their free slots and the gyms (public); the booking
 * is {@link MyAppointmentResource}.
 */
@Path("/appointments")
@Produces(MediaType.APPLICATION_JSON)
public class AppointmentResource {

    /**
     * A service booked as an appointment, as the SPA shows it.
     *
     * @param trial the business's trial that opens the service, if one is on sale: offered to newcomers
     */
    public record Service(UUID id, String name, String description, int durationMinutes,
                          List<ShoppingClient.FormatPrice> formats, int maxPeople, boolean equipmentIncluded, Trial trial) {
    }

    /** A pass to try the business (profile tag TRIAL), for newcomers only. */
    public record Trial(UUID id, String name, Double price) {
    }

    /** @param address, postcode for a home session · venue for a gym session · people the client and companions */
    public record NewAppointment(UUID service, String format, LocalDateTime start, Integer people, String address,
                                 String postcode, UUID venue) {
    }

    /** What pta-booking may refuse, said to the participant (the SPA says it in their language from the code). */
    private static final Map<String, String> REFUSALS = Map.of(
            "SlotNotFree", "This slot was just taken: please choose another one.",
            "NoActiveSubscription", "You need a pass giving access to this service: buy one in the shop.",
            "OutsideHomeArea", "Home sessions are not offered at this postcode.",
            "AddressNeeded", "Please give the address of the session, with its postcode.",
            "VenueNeeded", "Please choose the gym.",
            "TooManyPeople", "Too many people for this service.",
            "FormatNotOffered", "This service is not offered in that format.");
    static final Set<String> FORMATS = Set.of("HOME", "REMOTE", "GYM");

    @RestClient
    AppointmentClient appointments;

    @RestClient
    ShoppingClient shopping;

    @Inject
    Participant participant;

    /** The services booked as appointments, on sale today, each with the trial that opens it, if any. */
    @GET
    @Path("/services")
    public Uni<List<Service>> services() {
        return Uni.combine().all().unis(shopping.articles(List.of("SESSION"), true),
                        shopping.articles(List.of("SUBSCRIPTION", "PASS"), true)
                                .onFailure().recoverWithItem(List.of())) // the trial is a nicety
                .with((list, offers) -> list.stream()
                        .filter(a -> a.appointment() != null)
                        .map(a -> new Service(a.id().id(), a.name().content(), a.description() == null ? null : a.description().content(),
                                a.appointment().durationMinutes(), a.appointment().formats(), a.appointment().maxPeople(),
                                a.appointment().equipmentIncluded(), trialFor(a, offers)))
                        .toList())
                .onFailure().transform(f -> Problems.relay(f, status -> null, "Appointments are temporarily unavailable."));
    }

    /** The trial on sale that opens the service (the booking's rule: its grants cover the service's profile). */
    private static Trial trialFor(ShoppingClient.Article service, List<ShoppingClient.Article> offers) {
        return offers.stream()
                .filter(o -> o.hasProfile("TRIAL") && o.grants() != null && o.grants().containsAll(service.profile()))
                .findFirst()
                .map(o -> new Trial(o.id().id(), o.name().content(), o.price() == null ? null : o.price().value()))
                .orElse(null);
    }

    /** The free slots of the service in the format, by default the coming week. */
    @GET
    @Path("/slots")
    public Uni<List<AppointmentClient.Slot>> slots(@RestQuery UUID service, @RestQuery String format, @RestQuery LocalDate from,
                                                   @RestQuery LocalDate to, @RestQuery String postcode) {
        if (service == null || format == null || !FORMATS.contains(format)) {
            throw Problems.problem(400, "Please choose a service and where it takes place.");
        }
        return appointments.slots(service, format, from, to, postcode)
                .onFailure().transform(f -> Problems.relay(f, status -> null, "Appointments are temporarily unavailable."));
    }

    /** The gyms where sessions can take place. */
    @GET
    @Path("/gyms")
    public Uni<List<AppointmentClient.Venue>> gyms() {
        return appointments.venues()
                .onFailure().transform(f -> Problems.relay(f, status -> null, "Appointments are temporarily unavailable."));
    }

    /** pta-booking's refusal, with its code; anything else: the service is unavailable. */
    static Throwable refusal(Throwable failure) {
        if (failure instanceof WebApplicationException wae && wae.getResponse().getStatus() < 500) {
            String code = null;
            try {
                var body = wae.getResponse().getEntity() instanceof Map<?, ?> map ? map : wae.getResponse().readEntity(Map.class);
                code = body == null ? null : (String) body.get("code");
            } catch (RuntimeException ignored) {
                // no readable body
            }
            var status = wae.getResponse().getStatus();
            return Problems.problem(status, REFUSALS.getOrDefault(code, "This appointment cannot be booked."), code);
        }
        return Problems.relay(failure, status -> null, "Appointments are temporarily unavailable.");
    }
}
