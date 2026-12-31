package ch.obya.pta.customer.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import ch.obya.pta.customer.domain.util.CustomerProblem;

/**
 * An invitation sent to an e-mail address: a link that lets one person register as a new client of the business and get
 * a free pass for one session. The link's token is known to its recipient only: its hash is kept.
 *
 * @param addressKey a keyed hash of the address: tells an address invited before once the address itself is forgotten
 * @param address    null once forgotten: the link is used, cancelled or expired (see {@link #addressNeeded})
 * @param sessions   the session articles offered when it was sent
 * @param usedBy     the customer who registered with it
 * @param session    the session article they chose
 * @param passGiven  whether their free pass was given
 */
public record Invitation(UUID id, String tokenHash, String addressKey, String address, Inviter inviter, String language,
                         List<UUID> sessions, Instant sentAt, Instant expiresAt, Status status, UUID usedBy, Instant usedAt,
                         UUID session, boolean passGiven) {

    /** How long the link works. */
    public static final Duration VALIDITY = Duration.ofDays(30);

    /** As stored; {@link State} also tells the expired ones. */
    public enum Status {SENT, USED, CANCELLED}

    public enum State {SENT, USED, CANCELLED, EXPIRED}

    /**
     * Who invites.
     *
     * @param id   the customer's id, or the account's of who works for the business
     * @param name null once the customer is forgotten
     */
    public record Inviter(Kind kind, String id, String name) {
        public enum Kind {OWNER, STAFF, COACH, CUSTOMER}

        public boolean customer() {
            return kind == Kind.CUSTOMER;
        }

        /** The same, without a name. */
        Inviter nobody() {
            return new Inviter(kind, id, null);
        }
    }

    public Invitation {
        sessions = sessions == null ? List.of() : List.copyOf(sessions);
    }

    public static Invitation send(String tokenHash, String addressKey, String address, Inviter inviter, String language,
                                  List<UUID> sessions, Instant now) {
        return new Invitation(UUID.randomUUID(), tokenHash, addressKey, address, inviter, language, sessions, now,
                now.plus(VALIDITY), Status.SENT, null, null, null, false);
    }

    public State state(Instant now) {
        return switch (status) {
            case USED -> State.USED;
            case CANCELLED -> State.CANCELLED;
            case SENT -> now.isBefore(expiresAt) ? State.SENT : State.EXPIRED;
        };
    }

    /** Its link no longer works; refused once used. */
    public Invitation cancel() {
        if (status == Status.USED) throw CustomerProblem.InvitationNotOpen.toException(State.USED).get();
        return with(address, Status.CANCELLED, usedBy, usedAt, session, passGiven);
    }

    /** Cancelled for another link that could not be sent: it works again. */
    public Invitation reopen() {
        return status == Status.CANCELLED ? with(address, Status.SENT, usedBy, usedAt, session, passGiven) : this;
    }

    /**
     * The customer just registered with it, once: the pass for the session is then to be given. The same customer again
     * (what was interrupted) may choose another session until the pass is given.
     */
    public Invitation use(UUID customer, UUID session, Instant now) {
        if (usedBy(customer)) return passGiven ? this : with(address, status, usedBy, usedAt, session, false);
        var state = state(now);
        if (state != State.SENT) throw CustomerProblem.InvitationNotOpen.toException(state).get();
        return with(address, Status.USED, customer, now, session, false);
    }

    public boolean usedBy(UUID customer) {
        return status == Status.USED && customer.equals(usedBy);
    }

    /**
     * Whether it keeps this client from inviting the address: any but a cancelled one, and theirs even cancelled, so that
     * a client writes to someone once.
     */
    public boolean closesTo(Inviter client) {
        return status != Status.CANCELLED || inviter.customer() && inviter.id().equals(client.id());
    }

    public Invitation given() {
        return with(address, status, usedBy, usedAt, session, true);
    }

    /** While its link works; afterwards {@code addressKey} is enough. */
    public boolean addressNeeded(Instant now) {
        return state(now) == State.SENT;
    }

    public Invitation forgetAddress() {
        return with(null, status, usedBy, usedAt, session, passGiven);
    }

    /** Who sent it is not named any more: they left long ago. */
    public Invitation forgetInviter() {
        return new Invitation(id, tokenHash, addressKey, address, inviter.nobody(), language, sessions, sentAt, expiresAt, status,
                usedBy, usedAt, session, passGiven);
    }

    private Invitation with(String address, Status status, UUID usedBy, Instant usedAt, UUID session, boolean passGiven) {
        return new Invitation(id, tokenHash, addressKey, address, inviter, language, sessions, sentAt, expiresAt, status,
                usedBy, usedAt, session, passGiven);
    }
}
