package ch.obya.pta.customer.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import ch.obya.pta.customer.domain.util.CustomerProblem;

/**
 * What a client gets for a new client they brought: a free session, once the friend they invited has a session booked;
 * months or sessions, once a new client used the subscription or pass they offered.
 *
 * @param id          the invitation's or the gift's: each brings one reward at most
 * @param client      whose it is
 * @param friend      the new client; never told to {@code client}
 * @param article     the session chosen, or the subscription or pass that was offered; null: not chosen yet
 * @param articleName null for a session
 * @param amount      1 session, or how many months or sessions
 * @param sessions    those to choose from when it was earned; the owner may offer others since
 * @param from        the first day they have it; null: not chosen yet
 * @param mailed      whether they were told, or can't be
 * @param triedAt     when the last e-mail was tried
 */
public record Reward(UUID id, Source source, UUID client, UUID friend, Kind kind, UUID article, String articleName, int amount,
                     List<UUID> sessions, Instant earnedAt, Status status, LocalDate from, LocalDate to, boolean mailed,
                     Instant triedAt) {

    /** How long a session may be chosen. */
    public static final Period CHOICE = Period.ofYears(1);

    /** How long, and how often, an e-mail the mail server refuses is tried again. */
    public static final Duration TELLING = Duration.ofDays(1);
    private static final Duration AGAIN = Duration.ofHours(1);

    public enum Source {INVITATION, GIFT}

    /** One session to choose, months of a subscription, or sessions of a pass. */
    public enum Kind {SESSION, MONTHS, SESSIONS}

    /** As stored; {@link State} also tells the expired ones. */
    public enum Status {TO_CHOOSE, GIVEN}

    public enum State {TO_CHOOSE, GIVEN, EXPIRED}

    public Reward {
        sessions = sessions == null ? List.of() : List.copyOf(sessions);
    }

    /** A session to choose among {@code sessions}. */
    public static Reward session(Invitation invitation, List<UUID> sessions, Instant now) {
        return new Reward(invitation.id(), Source.INVITATION, UUID.fromString(invitation.inviter().id()), invitation.usedBy(),
                Kind.SESSION, null, null, 1, sessions, now, Status.TO_CHOOSE, null, null, false, null);
    }

    /** What was announced for the gift, given from {@code from} to {@code to}. */
    public static Reward of(Gift gift, LocalDate from, LocalDate to, Instant now) {
        return new Reward(gift.id(), Source.GIFT, UUID.fromString(gift.giver().id()), gift.usedBy(),
                gift.item().sessions() == null ? Kind.MONTHS : Kind.SESSIONS, gift.item().article(), gift.item().name(),
                gift.reward(), List.of(), now, Status.GIVEN, from, to, false, null);
    }

    public State state(Instant now) {
        return switch (status) {
            case GIVEN -> State.GIVEN;
            case TO_CHOOSE -> now.isBefore(chooseBefore()) ? State.TO_CHOOSE : State.EXPIRED;
        };
    }

    public Instant chooseBefore() {
        return earnedAt.atZone(ZoneOffset.UTC).plus(CHOICE).toInstant();
    }

    /** They have the session they chose. */
    public Reward chosen(UUID session, LocalDate from, LocalDate to) {
        return new Reward(id, source, client, friend, kind, session, articleName, amount, sessions, earnedAt, Status.GIVEN, from, to,
                mailed, triedAt);
    }

    public RuntimeException notOpen(Instant now) {
        return CustomerProblem.RewardNotOpen.toException(state(now)).get();
    }

    /** Whether an e-mail is to be tried now. */
    public boolean toTell(Instant now) {
        return !mailed && now.isBefore(earnedAt.plus(TELLING)) && (triedAt == null || !now.isBefore(triedAt.plus(AGAIN)));
    }

    public Reward telling(Instant now) {
        return with(false, now);
    }

    public Reward told() {
        return with(true, triedAt);
    }

    private Reward with(boolean mailed, Instant triedAt) {
        return new Reward(id, source, client, friend, kind, article, articleName, amount, sessions, earnedAt, status, from, to, mailed, triedAt);
    }
}
