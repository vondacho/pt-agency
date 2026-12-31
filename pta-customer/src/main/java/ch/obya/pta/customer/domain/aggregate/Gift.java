package ch.obya.pta.customer.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.UUID;

import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.SubscriptionId;

/**
 * A pass or a subscription offered to an e-mail address: a link that gives it, once, to a customer, new or not. The
 * owner's is sent at once; anyone else's once they paid for it ({@code payment}). The link's token is known to its
 * recipient only: its hash is kept.
 *
 * @param tokenHash    null until paid
 * @param address      null once forgotten: the link is used, cancelled or expired (see {@link #addressNeeded})
 * @param message      the giver's own words; null: none, or forgotten with the address
 * @param sentAt       when the last e-mail left, or was tried
 * @param sends        how many e-mails were asked for
 * @param mailed       whether the mail server took the last one
 * @param sendingSince an e-mail is being sent; null: none
 * @param payment      the order it was paid with (pta-invoicing); null: free, or not paid yet
 * @param usedBy       the customer whose it is
 * @param given        whether they have their subscription
 * @param reward       the months or sessions announced to the client who offers, for a new client; null: nothing
 * @param newClient    whether who used it was a new client then; null: not used
 */
public record Gift(UUID id, String tokenHash, String address, Inviter giver, String language, String message, Item item,
                   Instant createdAt, Instant sentAt, Instant expiresAt, Status status, int sends, boolean mailed,
                   Instant sendingSince, String payment, UUID usedBy, Instant usedAt, boolean given, Integer reward,
                   Boolean newClient) {

    /** How long the link works, from the day it was offered or paid. */
    public static final Period VALIDITY = Period.ofYears(1);

    /** The e-mails of a gift: the first, then again, to the same address or another. */
    public static final int MOST_SENDS = 4;

    public static final int LONGEST_MESSAGE = 300;

    /** After this long, an e-mail still being sent is taken for lost. */
    private static final Duration SENDING = Duration.ofSeconds(45);

    /** As stored; {@link State} also tells the expired ones. */
    public enum Status {UNPAID, SENT, USED, CANCELLED}

    public enum State {UNPAID, SENT, USED, CANCELLED, EXPIRED}

    /**
     * What is offered, on the article's terms that day.
     *
     * @param duration how long it lasts, as {@link Period#toString()}
     * @param sessions the sessions included; null: unlimited
     */
    public record Item(UUID article, String name, String duration, Integer sessions) {
        /** The subscription it gives from {@code from}. */
        public Subscription from(LocalDate from) {
            return from(SubscriptionId.create(), from, false);
        }

        /** The same, earned rather than sold. */
        public Subscription reward(SubscriptionId id, LocalDate from) {
            return from(id, from, true);
        }

        private Subscription from(SubscriptionId id, LocalDate from, boolean reward) {
            return new Subscription(id, new Validity(from, from.plus(Period.parse(duration)).minusDays(1)),
                    sessions == null ? null : Quota.limited(sessions), sessions == null ? 0 : sessions, new ArticleId(article), false, reward);
        }
    }

    /** Not paid yet. */
    public static Gift offer(String address, Inviter giver, String language, String message, Item item, Integer reward,
                             Instant now) {
        return new Gift(UUID.randomUUID(), null, address, giver, language, message, item, now, null, null, Status.UNPAID,
                0, false, null, null, null, null, false, reward, null);
    }

    public State state(Instant now) {
        return switch (status) {
            case UNPAID -> State.UNPAID;
            case USED -> State.USED;
            case CANCELLED -> State.CANCELLED;
            case SENT -> now.isBefore(expiresAt) ? State.SENT : State.EXPIRED;
        };
    }

    /**
     * Its link is about to leave: free, or paid with {@code payment}. Asked again while the mail server did not take the
     * first (the payment is notified more than once), with another link; refused while one is on its way.
     */
    public Gift send(String tokenHash, String payment, Instant now) {
        var again = status == Status.SENT && payment != null && payment.equals(this.payment) && !mailed;
        if (status != Status.UNPAID && !again) throw notOpen(now);
        if (sending(now)) throw CustomerProblem.GiftBeingSent.toException().get();
        return new Gift(id, tokenHash, address, giver, language, message, item, createdAt, now,
                again ? expiresAt : now.atZone(java.time.ZoneOffset.UTC).plus(VALIDITY).toInstant(), Status.SENT,
                again ? sends : 1, false, now, payment, null, null, false, reward, null);
    }

    /** Another link, to this address: the former no longer works. */
    public Gift sendAgain(String tokenHash, String address, Instant now) {
        if (state(now) != State.SENT) throw notOpen(now);
        if (sends >= MOST_SENDS) throw CustomerProblem.GiftLimitReached.toException("%d e-mails each".formatted(MOST_SENDS)).get();
        if (sending(now)) throw CustomerProblem.GiftBeingSent.toException().get();
        return new Gift(id, tokenHash, address, giver, language, message, item, createdAt, now, expiresAt, status, sends + 1,
                false, now, payment, null, null, false, reward, null);
    }

    /** What became of the e-mail; of one sent since with another link, nothing. */
    public Gift sent(String tokenHash, boolean mailed) {
        if (!tokenHash.equals(this.tokenHash)) return this;
        return new Gift(id, tokenHash, address, giver, language, message, item, createdAt, sentAt, expiresAt, status, sends,
                mailed, null, payment, usedBy, usedAt, given, reward, newClient);
    }

    private boolean sending(Instant now) {
        return sendingSince != null && now.isBefore(sendingSince.plus(SENDING));
    }

    /** Its link no longer works; refused once used or expired. Idempotent. */
    public Gift cancel(Instant now) {
        if (status == Status.CANCELLED) return this;
        if (status == Status.USED || state(now) == State.EXPIRED) throw notOpen(now);
        return with(address, message, Status.CANCELLED, usedBy, usedAt, given);
    }

    /**
     * The customer takes it, once: their subscription is then to be given. The same customer may ask again.
     *
     * @param newcomer whether they never were a client before
     */
    public Gift use(UUID customer, boolean newcomer, Instant now) {
        if (usedBy(customer)) return this;
        if (state(now) != State.SENT) throw notOpen(now);
        return new Gift(id, tokenHash, address, giver, language, message, item, createdAt, sentAt, expiresAt, Status.USED, sends,
                mailed, sendingSince, payment, customer, now, false, reward, newcomer);
    }

    public boolean usedBy(UUID customer) {
        return status == Status.USED && customer.equals(usedBy);
    }

    /** Whether a client brought a new one with it, other than themself. */
    public boolean broughtNewClient() {
        return giver.customer() && status == Status.USED && Boolean.TRUE.equals(newClient) && !giver.id().equals(usedBy.toString());
    }

    public Gift markGiven() {
        return with(address, message, status, usedBy, usedAt, true);
    }

    /** While its link works, or may be paid. */
    public boolean addressNeeded(Instant now) {
        var state = state(now);
        return state == State.SENT || state == State.UNPAID;
    }

    public Gift forgetAddress() {
        return with(null, null, status, usedBy, usedAt, given);
    }

    /** Neither who offered it nor their words stay: they left long ago. */
    public Gift forgetGiver() {
        return new Gift(id, tokenHash, address, giver.nobody(), language, null, item, createdAt, sentAt, expiresAt, status, sends,
                mailed, sendingSince, payment, usedBy, usedAt, given, reward, newClient);
    }

    /** What was written to who received it: they left long ago. */
    public Gift forgetMessage() {
        return with(address, null, status, usedBy, usedAt, given);
    }

    private Gift with(String address, String message, Status status, UUID usedBy, Instant usedAt, boolean given) {
        return new Gift(id, tokenHash, address, giver, language, message, item, createdAt, sentAt, expiresAt, status, sends,
                mailed, sendingSince, payment, usedBy, usedAt, given, reward, newClient);
    }

    private RuntimeException notOpen(Instant now) {
        return CustomerProblem.GiftNotOpen.toException(state(now)).get();
    }
}
