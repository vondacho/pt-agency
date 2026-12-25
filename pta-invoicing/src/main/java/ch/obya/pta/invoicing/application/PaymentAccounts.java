package ch.obya.pta.invoicing.application;

import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.invoicing.application.PaymentGateway.AccountState;
import ch.obya.pta.invoicing.domain.InvoicingProblem;
import ch.obya.pta.invoicing.domain.Merchant;

/**
 * Where a business's customers' money goes, and in which currency. Each business connects its own Stripe account
 * (Stripe Connect, onboarding on Stripe's pages) and is the merchant of record of its payments, the platform taking
 * {@code pta.payment.application-fee-percent} of each. One business may instead be paid on the platform key's own
 * account ({@code pta.payment.own-account-business}: a deployment from before the platform, whose key is the coach's).
 */
@ApplicationScoped
public class PaymentAccounts {

    private static final Logger LOG = Logger.getLogger(PaymentAccounts.class);

    /** How a business is paid. */
    public enum Mode {
        /** on its connected account */
        CONNECTED,
        /** on the platform key's own account */
        OWN_ACCOUNT,
        /** not yet: no account connected, or the payment provider not configured */
        NONE
    }

    /**
     * @param account          the connected account, if any
     * @param chargesEnabled   payments can be taken
     * @param detailsSubmitted the onboarding was gone through
     */
    /** @param demo a demo business: never paid online, nothing to connect */
    public record Status(Mode mode, String account, boolean chargesEnabled, boolean detailsSubmitted,
                         boolean payoutsEnabled, String currency, boolean demo) {
    }

    /** Whom an order pays: a connected account, or {@code null} for the platform's own; the fee in percent. */
    public record Payee(String account, double feePercent) {

        /** The platform's fee on {@code amount}, in the same unit; none on the platform's own account. */
        public long fee(long amount) {
            return account == null ? 0 : Math.round(amount * feePercent / 100);
        }
    }

    @Inject
    PaymentGateway gateway;

    @Inject
    MerchantRepository merchants;

    @Inject
    Businesses businesses;

    @Inject
    TenantContext context;

    @Inject
    Tenants tenants;

    @ConfigProperty(name = "pta.payment.own-account-business")
    Optional<String> ownAccountBusiness;

    @ConfigProperty(name = "pta.payment.application-fee-percent", defaultValue = "0")
    double feePercent;

    @ConfigProperty(name = "pta.payment.currency")
    String defaultCurrency;

    private boolean ownAccount() {
        var business = context.current().value();
        return ownAccountBusiness.map(String::strip).filter(business::equals).isPresent();
    }

    /** The business's currency: pta-tenant's, or {@code pta.payment.currency} for a business it does not know. */
    public Uni<String> currency() {
        return businesses.currency().map(c -> c.orElse(defaultCurrency.toLowerCase(java.util.Locale.ROOT)));
    }

    /** How the business is paid; a connected account not taking payments yet is asked again. */
    public Uni<Status> status() {
        return currency().flatMap(currency -> businesses.demo().flatMap(demo -> {
            if (demo) return Uni.createFrom().item(new Status(Mode.NONE, null, false, false, false, currency, true));
            if (!gateway.available()) return Uni.createFrom().item(new Status(Mode.NONE, null, false, false, false, currency, false));
            if (ownAccount()) return Uni.createFrom().item(new Status(Mode.OWN_ACCOUNT, null, true, true, true, currency, false));
            return merchants.find().flatMap(m -> {
                if (m == null) return Uni.createFrom().item(new Status(Mode.NONE, null, false, false, false, currency, false));
                Uni<Merchant> fresh = m.chargesEnabled() && m.payoutsEnabled() ? Uni.createFrom().item(m) : refresh(m);
                return fresh.map(f -> new Status(f.chargesEnabled() ? Mode.CONNECTED : Mode.NONE, f.account(),
                        f.chargesEnabled(), f.detailsSubmitted(), f.payoutsEnabled(), currency, false));
            });
        }));
    }

    /** Fails with {@code DemoBusiness} for a demo business: it is never paid online. */
    private Uni<Void> notDemo() {
        return notDemo(context.current().value());
    }

    /** Fails with {@code DemoBusiness} when the business is a demo one: it neither pays nor is paid online. */
    public Uni<Void> notDemo(String business) {
        return businesses.demo(business).flatMap(demo -> demo
                ? Uni.createFrom().failure(InvoicingProblem.DemoBusiness.toException(business).get())
                : Uni.createFrom().voidItem());
    }

    private Uni<Merchant> refresh(Merchant merchant) {
        return gateway.account(merchant.account())
                .flatMap(a -> merchants.save(merchant.with(a.chargesEnabled(), a.detailsSubmitted(), a.payoutsEnabled())))
                .onFailure().recoverWithItem(merchant);
    }

    /** Whether the business's customers can pay online now. */
    public Uni<Boolean> available() {
        return status().map(s -> s.mode() != Mode.NONE).onFailure().recoverWithItem(false);
    }

    /** Whom the business's orders pay; fails with {@code DemoBusiness}, {@code PaymentUnavailable} or {@code PaymentsNotConnected}. */
    public Uni<Payee> payee() {
        return notDemo().flatMap(x -> payeeOfBusiness());
    }

    private Uni<Payee> payeeOfBusiness() {
        if (!gateway.available()) return Uni.createFrom().failure(InvoicingProblem.PaymentUnavailable.toException().get());
        if (ownAccount()) return Uni.createFrom().item(new Payee(null, 0));
        return merchants.find().map(m -> {
            if (m == null) throw InvoicingProblem.PaymentsNotConnected.toException("no Stripe account connected").get();
            if (!m.chargesEnabled()) throw InvoicingProblem.PaymentsNotConnected.toException("Stripe does not let the account take payments yet").get();
            return new Payee(m.account(), feePercent);
        });
    }

    /**
     * A link to Stripe's onboarding for the business's account, created first if none: the business tells Stripe who
     * it is and where to pay it out, then comes back to {@code returnUrl}.
     */
    public Uni<String> onboarding(String email, String country, String returnUrl, String refreshUrl) {
        var business = context.current().value();
        if (ownAccount()) return Uni.createFrom().failure(InvoicingProblem.OwnAccount.toException(business).get());
        return notDemo().flatMap(x -> merchants.find())
                .flatMap(m -> m != null ? Uni.createFrom().item(m)
                        : gateway.createAccount(business, email, country)
                                .flatMap(account -> merchants.save(Merchant.connected(account)))
                                .invoke(created -> LOG.infof("business %s connected Stripe account %s", business, created.account())))
                .flatMap(m -> gateway.onboardingLink(m.account(), refreshUrl, returnUrl));
    }

    /** Stripe told about a connected account: its business's merchant follows. */
    public Uni<Void> onAccountUpdated(AccountState state) {
        return merchants.tenantOfAccount(state.account())
                .onItem().ifNotNull().transformToUni(tenant -> tenants.run(TenantId.of(tenant), () -> merchants.find()
                        .onItem().ifNotNull().transformToUni(m -> merchants.save(
                                m.with(state.chargesEnabled(), state.detailsSubmitted(), state.payoutsEnabled())))))
                .replaceWithVoid();
    }
}
