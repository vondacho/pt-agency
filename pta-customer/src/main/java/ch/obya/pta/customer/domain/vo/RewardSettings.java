package ch.obya.pta.customer.domain.vo;

import java.util.Map;
import java.util.UUID;

import ch.obya.pta.customer.domain.util.CustomerProblem;

/**
 * What the owner gives clients who bring new ones.
 *
 * @param forInvitations whether a client gets a free session for each friend they invited who booked theirs
 * @param forGifts       for each subscription, the months, and for each pass, the sessions a client gets once a new client
 *                       used the one they offered; one that is not there brings nothing
 */
public record RewardSettings(boolean forInvitations, Map<UUID, Integer> forGifts) {

    public static final int MOST_MONTHS = 12;
    public static final int MOST_SESSIONS = 50;

    /** Until the owner decides: no rewards. */
    public static final RewardSettings DEFAULT = new RewardSettings(false, Map.of());

    public RewardSettings {
        forGifts = forGifts == null ? Map.of() : Map.copyOf(forGifts);
        forGifts.values().forEach(n -> {
            if (n < 1 || n > MOST_SESSIONS) throw CustomerProblem.RewardInvalid.toException("between 1 and %d".formatted(MOST_SESSIONS)).get();
        });
    }
}
