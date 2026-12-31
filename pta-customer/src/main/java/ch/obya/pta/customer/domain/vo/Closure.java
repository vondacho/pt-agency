package ch.obya.pta.customer.domain.vo;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A customer's account was closed, and possibly opened again since. pta-booking and pta-training are to be told, whether
 * it was opened again or not; the customer, by e-mail, once both know.
 *
 * @param reopenedAt      null while it is closed
 * @param cancelled       their sessions pta-booking cancelled
 * @param bookingTold     pta-booking cancelled them
 * @param trainingTold    pta-training erased their health answers
 * @param mailed          the e-mail left, or has no use any more
 * @param triedAt         when it was last tried to tell them
 * @param erasedAt        when who they were was erased, long after or as they asked; null until then
 * @param forgotten       the same is done everywhere: on what they offered, in pta-booking and in pta-training
 */
@lombok.Builder(builderClassName = "Builder", toBuilder = true)
public record Closure(Instant at, By by, Instant reopenedAt, List<Lost> cancelled, boolean bookingTold, boolean trainingTold,
                      boolean mailed, Instant triedAt, Instant erasedAt, boolean forgotten) {

    public enum By {CLIENT, OWNER}

    /** What a cancelled session gave back. */
    public enum Given {
        /** the session, on their pass */
        PASS,
        /** the payment, refunded */
        PAYMENT,
        /** nothing: they waited for a seat, or it was not confirmed yet */
        NOT_CHARGED,
        /** nothing: their subscription is unlimited */
        INCLUDED,
        /** nothing: the course's deadline to cancel was over */
        TOO_LATE
    }

    /** A session to come that closing the account cancels; {@code title} may be its article's name. */
    public record Lost(UUID article, String title, LocalDateTime start, LocalDateTime stop, Given given) {
    }

    /** Between two attempts; another instance may be at it meanwhile. */
    static final Duration PATIENCE = Duration.ofSeconds(50);

    /** After that, an e-mail the mail server refuses is given up; the services are told however late. */
    static final Duration MAILABLE = Duration.ofDays(2);

    public Closure {
        cancelled = cancelled == null ? List.of() : List.copyOf(cancelled);
    }

    public static Closure of(By by, Instant at) {
        return builder().at(at).by(by).build();
    }

    public boolean closed() {
        return reopenedAt == null;
    }

    /** What they booked or answered before is cancelled and erased; since, their account was open again. */
    public Instant until(Instant now) {
        return closed() ? now : reopenedAt;
    }

    public boolean settled() {
        return bookingTold && trainingTold && mailed;
    }

    public boolean toSettle(Instant now) {
        return !settled() && (triedAt == null || !triedAt.plus(PATIENCE).isAfter(now));
    }

    /** The e-mail is of no use once the account is open again, or too late. */
    public boolean toMail(Instant now) {
        return !mailed && closed() && at.plus(MAILABLE).isAfter(now);
    }

    public Closure reopened(Instant now) {
        return toBuilder().reopenedAt(now).build();
    }

    public Closure trying(Instant now) {
        return toBuilder().triedAt(now).build();
    }

    public Closure bookingKnows(List<Lost> cancelled) {
        return toBuilder().cancelled(cancelled).bookingTold(true).build();
    }

    public Closure trainingKnows() {
        return toBuilder().trainingTold(true).build();
    }

    public Closure customerKnows() {
        return toBuilder().mailed(true).build();
    }

    /** Nobody is written to any more. */
    public Closure erased(Instant now) {
        return toBuilder().erasedAt(now).mailed(true).build();
    }

    public Closure forgottenEverywhere() {
        return toBuilder().forgotten(true).build();
    }
}
