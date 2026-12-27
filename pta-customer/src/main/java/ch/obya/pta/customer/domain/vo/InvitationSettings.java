package ch.obya.pta.customer.domain.vo;

import java.util.List;
import java.util.UUID;

import ch.obya.pta.customer.domain.util.CustomerProblem;

/**
 * What the owner decided about invitations.
 *
 * @param sessions         the session articles an invited person may choose from; none: nobody invites
 * @param clientsMayInvite whether clients invite too, not only who works for the business
 * @param perClientPerYear how many invitations a client may send in a calendar year
 */
public record InvitationSettings(List<UUID> sessions, boolean clientsMayInvite, int perClientPerYear) {

    public static final int MOST_PER_CLIENT = 100;

    /** Until the owner decides: no invitations. */
    public static final InvitationSettings DEFAULT = new InvitationSettings(List.of(), false, 5);

    public InvitationSettings {
        sessions = sessions == null ? List.of() : sessions.stream().distinct().toList();
        if (perClientPerYear < 1 || perClientPerYear > MOST_PER_CLIENT) {
            throw CustomerProblem.InvitationLimitInvalid.toException(MOST_PER_CLIENT).get();
        }
    }
}
