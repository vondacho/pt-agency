package ch.obya.pta.invoicing.infrastructure.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.eclipse.microprofile.openapi.annotations.responses.APIResponseSchema;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.CheckoutService;
import ch.obya.pta.invoicing.domain.Order;

/** Checkouts and orders. */
@Produces({"application/json", "application/problem+json"})
@Path("/")
public class CheckoutResource {

    /**
     * @param startDate  first day of the subscription (default today)
     * @param successUrl where Stripe sends the customer back once paid; {@code {order}} is replaced by the order's id
     * @param cancelUrl  where Stripe sends the customer back when they give up
     * @param language   the customer's language (fr, en, de, es, pt): the checkout's; default the provider's choice
     */
    public record NewCheckout(UUID customer, UUID article, LocalDate startDate, String successUrl, String cancelUrl,
                              String language) {
    }

    /**
     * @param session the slot held for the customer in pta-booking
     * @param format  where the session takes place (HOME, REMOTE, GYM): its price
     * @param day     the session's day
     */
    public record NewAppointmentCheckout(UUID customer, UUID article, String format, UUID session, LocalDate day,
                                         String successUrl, String cancelUrl, String language) {
    }

    /**
     * @param buyer the business buying the pack (its slug)
     * @param email the buyer's address, to pre-fill the checkout
     */
    public record NewLicenceCheckout(String buyer, UUID pack, String email, String successUrl, String cancelUrl, String language) {
    }

    /**
     * @param buyer the business buying the product or digital product (its slug)
     * @param email the buyer's address, to pre-fill the checkout
     */
    public record NewBusinessCheckout(String buyer, UUID article, String email, String successUrl, String cancelUrl, String language) {
    }

    /**
     * @param giver who offers the gift: a customer's id, or a coach's or a staff member's account
     * @param email the address of a coach or a staff member, to pre-fill the checkout
     */
    public record NewGiftCheckout(UUID gift, String giver, String email, String successUrl, String cancelUrl, String language) {
    }

    /** What a business bought from another ({@code seller}). */
    public record PurchaseDto(String seller, OrderDto order) {
    }

    public record Availability(boolean available) {
    }

    @Inject
    CheckoutService service;

    @Inject
    ch.obya.pta.common.tenant.TenantContext tenant;

    /** Whether the business's customers can pay online: the provider configured and the business's account ready. */
    @GET
    @Path("checkouts/availability")
    public Uni<Availability> availability() {
        return service.available().map(Availability::new);
    }

    /** Opens a checkout for a session in a held slot: booked once paid, refunded if the slot is lost meanwhile. */
    @POST
    @Path("checkouts/appointments")
    @ResponseStatus(201)
    @APIResponseSchema(value = OrderDto.class, responseCode = "201", responseDescription = "To be paid at checkoutUrl")
    public Uni<OrderDto> checkoutAppointment(NewAppointmentCheckout input) {
        if (input == null || input.customer() == null || input.article() == null || isBlank(input.format())
                || input.session() == null || input.day() == null || isBlank(input.successUrl()) || isBlank(input.cancelUrl())) {
            throw new BadRequestException("customer, article, format, session, day, successUrl and cancelUrl are required");
        }
        return service.checkoutAppointment(input.customer(), input.article(), input.format(), input.session(), input.day(),
                input.successUrl(), input.cancelUrl(), input.language()).map(OrderDto::from);
    }

    /**
     * Opens a checkout for another business to buy a pack of exercises of this one (the seller, {@code X-PTA-Tenant}):
     * paid to the seller, the pack granted once paid.
     */
    @POST
    @Path("checkouts/licences")
    @ResponseStatus(201)
    public Uni<OrderDto> checkoutLicence(NewLicenceCheckout input) {
        if (input == null || isBlank(input.buyer()) || input.pack() == null || isBlank(input.successUrl()) || isBlank(input.cancelUrl())) {
            throw new BadRequestException("buyer, pack, successUrl and cancelUrl are required");
        }
        return service.checkoutLicence(input.buyer(), input.pack(), input.email(), input.successUrl(), input.cancelUrl(),
                input.language()).map(OrderDto::from);
    }

    /**
     * Opens a checkout for another business to buy a product or a digital product of this one (the seller,
     * {@code X-PTA-Tenant}), at its price for businesses: paid to the seller.
     */
    @POST
    @Path("checkouts/businesses")
    @ResponseStatus(201)
    public Uni<OrderDto> checkoutBusiness(NewBusinessCheckout input) {
        if (input == null || isBlank(input.buyer()) || input.article() == null || isBlank(input.successUrl()) || isBlank(input.cancelUrl())) {
            throw new BadRequestException("buyer, article, successUrl and cancelUrl are required");
        }
        return service.checkoutBusiness(input.buyer(), input.article(), input.email(), input.successUrl(), input.cancelUrl(),
                input.language()).map(OrderDto::from);
    }

    /** Opens a checkout for the giver of a gift (pta-customer's) to pay it, or returns the one still open: its link leaves once paid. */
    @POST
    @Path("checkouts/gifts")
    @APIResponseSchema(value = OrderDto.class, responseCode = "201", responseDescription = "To be paid at checkoutUrl")
    @ResponseStatus(201)
    public Uni<OrderDto> checkoutGift(NewGiftCheckout input) {
        if (input == null || input.gift() == null || isBlank(input.giver()) || isBlank(input.successUrl()) || isBlank(input.cancelUrl())) {
            throw new BadRequestException("gift, giver, successUrl and cancelUrl are required");
        }
        return service.checkoutGift(input.gift(), input.giver(), input.email(), input.successUrl(), input.cancelUrl(),
                input.language()).map(OrderDto::from);
    }

    /** The orders of gifts that were paid, refunded since or not, the latest first. */
    @GET
    @Path("orders/gifts")
    public Uni<List<OrderDto>> gifts() {
        return service.giftOrders().map(list -> list.stream().map(OrderDto::from).toList());
    }

    /** Cancels the gift the order paid for and gives the payment back; refused (409) once it was used or has expired. Idempotent. */
    @POST
    @Path("orders/{id}/gift-refund")
    public Uni<OrderDto> refundGift(@RestPath UUID id) {
        return service.refundGift(id).map(OrderDto::from);
    }

    /** The products and digital products the request's business bought from others, paid, the latest first. */
    @GET
    @Path("purchases")
    public Uni<List<PurchaseDto>> purchases() {
        return service.boughtByBusiness(tenant.current().value())
                .map(l -> l.stream().map(p -> new PurchaseDto(p.tenant(), OrderDto.from(p.order()))).toList());
    }

    /** Opens a checkout: the order is pending until paid; the customer pays at {@code checkoutUrl}. */
    @POST
    @Path("checkouts")
    @ResponseStatus(201)
    @APIResponseSchema(value = OrderDto.class, responseCode = "201", responseDescription = "To be paid at checkoutUrl")
    public Uni<OrderDto> checkout(NewCheckout input) {
        if (input == null || input.customer() == null || input.article() == null
                || isBlank(input.successUrl()) || isBlank(input.cancelUrl())) {
            throw new BadRequestException("customer, article, successUrl and cancelUrl are required");
        }
        return service.checkout(input.customer(), input.article(), input.startDate(), input.successUrl(), input.cancelUrl(),
                        input.language())
                .map(OrderDto::from);
    }

    /** An order; with {@code customer}, only if it is that customer's; with {@code buyer}, only if that business's; with {@code account}, only if that coach's or staff member's. */
    @GET
    @Path("orders/{id}")
    public Uni<OrderDto> order(@RestPath UUID id, @RestQuery UUID customer, @RestQuery String buyer, @RestQuery String account) {
        return service.order(id, buyer != null && !buyer.isBlank() ? Order.businessAsCustomer(buyer)
                : account != null && !account.isBlank() ? Order.accountAsCustomer(account) : customer).map(OrderDto::from);
    }

    /** Orders in a status, e.g. PAID orders still waiting for their subscription. */
    @GET
    @Path("orders")
    public Uni<List<OrderDto>> orders(@RestQuery Order.Status status) {
        if (status == null) {
            throw new BadRequestException("status is required");
        }
        return service.ordersIn(status).map(list -> list.stream().map(OrderDto::from).toList());
    }

    /** What was paid to the business, refunded since or not, the latest payment first; at most the 200 latest. */
    @GET
    @Path("payments")
    public Uni<List<OrderDto>> payments() {
        return service.payments().map(list -> list.stream().map(OrderDto::from).toList());
    }

    public record Sold(boolean sold) {
    }

    /** Whether customers paid for the article (and were not refunded). */
    @GET
    @Path("articles/{id}/sold")
    public Uni<Sold> sold(@RestPath UUID id) {
        return service.sold(id).map(Sold::new);
    }

    /** The products paid online and waiting to be collected at the studio, oldest first. */
    @GET
    @Path("orders/to-collect")
    public Uni<List<OrderDto>> toCollect() {
        return service.toCollect().map(list -> list.stream().map(OrderDto::from).toList());
    }

    /** The order's product was handed over to the customer. Idempotent. */
    @POST
    @Path("orders/{id}/hand-over")
    public Uni<OrderDto> handOver(@RestPath UUID id) {
        return service.handOver(id).map(OrderDto::from);
    }

    /** A customer's orders, latest first. */
    @GET
    @Path("customers/{id}/orders")
    public Uni<List<OrderDto>> ordersOf(@RestPath UUID id) {
        return service.ordersOf(id).map(list -> list.stream().map(OrderDto::from).toList());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
