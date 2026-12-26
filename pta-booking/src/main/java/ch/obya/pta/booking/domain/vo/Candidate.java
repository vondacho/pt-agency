package ch.obya.pta.booking.domain.vo;

import java.util.Comparator;

/**
 * An instructor free for a session, and what the priority policy weighs: the staff's rating for this class and the
 * sessions they already lead that week. Each session of the week costs half a point of rating, so a better rated
 * instructor comes first until they lead two sessions more per point: the sessions are spread.
 *
 * @param rating   1 to 5; null: not rated for this class, weighed as {@value #UNRATED}
 * @param sessions the sessions, appointments included, they lead in the session's week
 */
public record Candidate(Instructor instructor, Integer rating, int sessions) {

    /** The middle of the scale: neither favoured nor put last. */
    static final double UNRATED = 3;
    static final double COST_OF_A_SESSION = 0.5;

    /** The best one first; as good: the one with fewer sessions, then by name. */
    public static final Comparator<Candidate> PRIORITY = Comparator.comparingDouble(Candidate::priority).reversed()
            .thenComparingInt(Candidate::sessions)
            .thenComparing(c -> c.instructor().name());

    public double priority() {
        return (rating == null ? UNRATED : rating) - COST_OF_A_SESSION * sessions;
    }
}
