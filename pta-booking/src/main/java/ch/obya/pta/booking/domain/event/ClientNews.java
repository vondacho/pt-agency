package ch.obya.pta.booking.domain.event;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import ch.obya.pta.common.domain.event.Event;

/**
 * What a client is to be told of their sessions, which someone else changed: one per client, action and kind, whatever
 * the number of sessions. pta-customer writes the e-mail. It holds all that is to be said: a cancelled session is no more.
 *
 * @param word a few words of the business; null: none
 */
public record ClientNews(Kind kind, ParticipantId participant, String word, List<Item> sessions, Instant timestamp) implements Event {

    public enum Kind {
        CANCELLED, MOVED, SEATED, CONFIRMED, COACH
    }

    /** What becomes of their booking, or was, of a session cancelled. */
    public enum Status {
        BOOKED, PREBOOKED, WAITING
    }

    /** What had paid for a cancelled session, and is given back. */
    public enum Paid {
        PASS, ONLINE, NOTHING
    }

    /** When and where. */
    public record Moment(LocalDateTime start, LocalDateTime stop, String place, String address) {
    }

    /**
     * @param before       what a moved session was; null otherwise
     * @param paid         of a cancelled session; null otherwise
     * @param subscription the one given back, if any
     * @param coach        who leads it now, of a personal training someone else led; null otherwise
     */
    public record Item(SessionId session, ArticleId article, String title, Moment now, Moment before, Status status, Paid paid,
                       SubscriptionId subscription, String coach) {
    }
}
