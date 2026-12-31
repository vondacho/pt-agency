package ch.obya.pta.customer.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Something that happened to the sessions a client booked, and that they are to be told by e-mail, once. What it says is
 * erased as soon as it is told, or useless; only its id stays, to know it when it comes again.
 *
 * @param id         pta-booking's message's
 * @param client     a customer; null once erased
 * @param word       a few words of the business, as it wrote them; may be null
 * @param receivedAt when it was heard of
 * @param triedAt    when an e-mail was tried last; null: never
 * @param open       whether it is still to be told
 */
public record News(UUID id, Kind kind, UUID client, String word, List<Session> sessions, Instant receivedAt, Instant triedAt, boolean open) {

    /** The businesses' own time: sessions are in it. */
    public static final ZoneId ZONE = ZoneId.of("Europe/Zurich");

    /** How long an e-mail the mail server refuses is tried again: every few minutes at first, then each hour. */
    private static final Duration TELLING = Duration.ofDays(3);
    private static final Duration SOON = Duration.ofHours(1);
    private static final Duration AGAIN_SOON = Duration.ofMinutes(5);
    private static final Duration AGAIN = Duration.ofHours(1);

    /** How long an id is kept: longer than JetStream keeps the message. */
    public static final Duration KEPT = Duration.ofDays(20);

    /**
     * CANCELLED: by the business; MOVED: another time or place; SEATED: a seat from the waiting list; CONFIRMED: enough
     * people signed up; COACH: another one leads it.
     */
    public enum Kind {CANCELLED, MOVED, SEATED, CONFIRMED, COACH}

    /** What the client has in the session: a seat, one until enough people signed up, or a place on the waiting list. */
    public enum Status {BOOKED, PREBOOKED, WAITING}

    /** What a cancelled session had cost, given back: a session of a pass, or an online payment. */
    public enum Paid {PASS, ONLINE, NOTHING}

    /**
     * A session as it is now, or was when it was cancelled.
     *
     * @param title        the article's name, or one of the session's own
     * @param place        where, as the business calls it
     * @param address      its postal address, if known
     * @param before       for MOVED: when and where it was
     * @param subscription for PASS: what paid for it
     * @param coach        who leads it now, when it was someone else before; null otherwise
     */
    public record Session(UUID id, UUID article, String title, LocalDateTime start, LocalDateTime stop, String place, String address,
                          Moment before, Status status, Paid paid, UUID subscription, String coach) {
        public Moment now() {
            return new Moment(start, stop, place, address);
        }
    }

    /** When and where. */
    public record Moment(LocalDateTime start, LocalDateTime stop, String place, String address) {
    }

    public static News of(UUID id, Kind kind, UUID client, String word, List<Session> sessions, Instant now) {
        return new News(id, kind, client, word == null || word.isBlank() ? null : word.strip(),
                sessions.stream().sorted(Comparator.comparing(Session::start)).toList(), now, null, true);
    }

    /** Whether an e-mail is to be tried now. */
    public boolean toTell(Instant now) {
        if (!open || useless(now)) return false;
        var again = now.isBefore(receivedAt.plus(SOON)) ? AGAIN_SOON : AGAIN;
        return triedAt == null || !now.isBefore(triedAt.plus(again));
    }

    /** Past the last of the sessions (for one moved, its former time too), or tried for too long. */
    public boolean useless(Instant now) {
        return !now.isBefore(receivedAt.plus(TELLING)) || sessions.stream()
                .flatMap(s -> s.before() == null ? Stream.of(s.start()) : Stream.of(s.start(), s.before().start()))
                .noneMatch(start -> start.atZone(ZONE).toInstant().isAfter(now));
    }

    public News telling(Instant now) {
        return new News(id, kind, client, word, sessions, receivedAt, now, open);
    }

    /** Told, or not to be any more: nothing of it is kept. */
    public News erased() {
        return new News(id, kind, null, null, List.of(), receivedAt, triedAt, false);
    }
}
