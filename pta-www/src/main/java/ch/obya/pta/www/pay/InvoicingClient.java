package ch.obya.pta.www.pay;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

/** Orders paid online, as held by pta-invoicing. */
@RegisterRestClient(configKey = "invoicing")
@org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
@Path("/")
public interface InvoicingClient {

    /** @param language the checkout's language (fr, en, de, es, pt), the participant's */
    record NewCheckout(UUID customer, UUID article, LocalDate startDate, String successUrl, String cancelUrl,
                       String language) {
    }

    /** A session in a slot held in pta-booking, paid when booked. */
    record NewAppointmentCheckout(UUID customer, UUID article, String format, UUID session, LocalDate day,
                                  String successUrl, String cancelUrl, String language) {
    }

    /** pta-invoicing's order; {@code amount} in centimes; {@code appointment}: the session, for a session paid when booked. */
    record Order(UUID id, UUID customer, UUID article, String articleName, long amount, String currency, LocalDate startDate,
                 String status, String checkoutUrl, Instant createdAt, Instant paidAt, Instant activatedAt,
                 UUID appointment, UUID program) {
        /** An order for a subscription, a pass or a session. */
        public Order(UUID id, UUID customer, UUID article, String articleName, long amount, String currency, LocalDate startDate,
                     String status, String checkoutUrl, Instant createdAt, Instant paidAt, Instant activatedAt, UUID appointment) {
            this(id, customer, article, articleName, amount, currency, startDate, status, checkoutUrl, createdAt, paidAt,
                    activatedAt, appointment, null);
        }
    }

    record Availability(boolean available) {
    }

    @GET
    @Path("checkouts/availability")
    Uni<Availability> availability();

    @POST
    @Path("checkouts")
    Uni<Order> checkout(NewCheckout checkout);

    @POST
    @Path("checkouts/appointments")
    Uni<Order> checkoutAppointment(NewAppointmentCheckout checkout);

    @GET
    @Path("orders/{id}")
    Uni<Order> order(@RestPath UUID id, @RestQuery UUID customer);

    @GET
    @Path("customers/{id}/orders")
    Uni<List<Order>> orders(@RestPath UUID id);
}
