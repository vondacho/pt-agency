package ch.obya.pta.customer.domain.entity;


import ch.obya.pta.common.domain.entity.BaseEntity;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.SubscriptionId;
import io.quarkus.logging.Log;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.Accessors;
import lombok.experimental.FieldDefaults;

import java.time.LocalDate;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

@Accessors(fluent = true)
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@Getter
public class Subscription extends BaseEntity<Subscription, SubscriptionId, Subscription.State> {

    private ArticleId articleId;
    /** Given by the business, not sold: a free pass for one session of the article, itself a session. */
    private boolean offered;
    /** Earned by bringing a new client, not sold. */
    private boolean reward;
    /** The sessions (pta-booking's ids) this subscription paid for: each once, whatever the retries. */
    private java.util.Set<String> charges = new java.util.LinkedHashSet<>();

    @lombok.Builder(builderClassName = "Builder", toBuilder = true, access = AccessLevel.PRIVATE)
    public record State(Validity validity, Quota quota, int credits) {
        public State {
            ifNullThrow(validity, CommonProblem.AttributeNotNull.toException("Subscription.validity"));
        }
    }

    public Subscription(SubscriptionId id, Validity validity, Quota quota, int credits, ArticleId articleId, boolean offered,
                        boolean reward) {
        super(id, new State(validity, quota, credits));
        this.articleId = articleId;
        this.offered = offered;
        this.reward = reward;
    }

    public Subscription(SubscriptionId id, Validity validity, Quota quota, int credits, ArticleId articleId) {
        this(id, validity, quota, credits, articleId, false, false);
    }

    public Subscription(Validity validity, Quota quota, int credits, ArticleId articleId) {
        this(SubscriptionId.create(), validity, quota, credits, articleId);
    }

    /** A free pass for one session of the article, valid one month from {@code from}. */
    public static Subscription freePass(SubscriptionId id, ArticleId session, LocalDate from, boolean reward) {
        return new Subscription(id, new Validity(from, from.plusMonths(1).minusDays(1)),
                new Quota(0, 1), 1, session, true, reward);
    }

    @Override
    protected Subscription.State cloneState() {
        return state.toBuilder().build();
    }

    /** Whether the subscription has no session limit (credits do not count). */
    public boolean unlimited() {
        return state.quota == null || state.quota.max() == null;
    }

    /**
     * Pays for a session: a limited subscription spends one of its credits, refused when none is left; an unlimited
     * one only records it. Paying again for the same session changes nothing.
     */
    public void chargeFor(String session) {
        if (charges.contains(session)) return;
        if (!unlimited()) charge();
        charges.add(session);
    }

    /** Gives back what a session cost (its booking was cancelled); nothing for a session not paid with it. */
    public void refundFor(String session) {
        if (!charges.remove(session)) return;
        if (!unlimited()) credit();
    }

    /** The sessions it paid for, as stored. */
    public java.util.Set<String> charges() {
        return java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(charges));
    }

    /** Restores the sessions paid for, for rehydration only. */
    public Subscription restoreCharges(java.util.Collection<String> sessions) {
        if (sessions != null) charges.addAll(sessions);
        return this;
    }

    public void charge() {
        ifThrow(() -> state.credits == 0, CustomerProblem.SubscriptionWithoutCredit.toException(id()));
        state = state.toBuilder().credits(state.credits - 1).build();
    }

    public void credit() {
        if (state.quota.max() != null && state.credits == state.quota.max()) {
            Log.info("Cannot add more credits to the subscription %s.");
        } else {
            state = state.toBuilder().credits(state.credits + 1).build();
        }
    }

    /** A free pass, or sessions earned: held beside another for the same article. */
    private boolean beside() {
        return offered || reward && !unlimited();
    }

    /** Whether both are for the same article and overlap; a free pass or sessions earned overlap nothing. */
    public boolean overlappedBy(Subscription other) {
        return !beside() && !other.beside() && articleId.equals(other.articleId) && state.validity.overlappedBy(other.state.validity);
    }

    public Subscription.Modifier modify() {
        return this.new Modifier();
    }

    //TODO
    public class Modifier {
        private final Subscription.State.Builder builder = state.toBuilder();

        public void done() {
            state = builder.build();
        }
    }
}
