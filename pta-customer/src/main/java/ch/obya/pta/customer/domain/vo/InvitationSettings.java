package ch.obya.pta.customer.domain.vo;

import java.util.List;
import java.util.UUID;

import ch.obya.pta.customer.domain.aggregate.Invitation.Inviter;
import ch.obya.pta.customer.domain.util.CustomerProblem;

/**
 * What the owner decided about invitations.
 *
 * @param sessions         the session articles an invited person may choose from; none: nobody invites
 * @param clientsMayInvite whether clients invite too, not only who works for the business
 * @param perClientPerYear how many people a client may invite in a calendar year
 * @param perCoachPerYear  the same for a coach; null (settings from before there was one): {@link #USUAL}
 * @param perStaffPerYear  the same for a member of the staff; the owner has no limit
 */
public record InvitationSettings(List<UUID> sessions, boolean clientsMayInvite, int perClientPerYear,
                                 Integer perCoachPerYear, Integer perStaffPerYear) {

    public static final int MOST = 100;

    /** A year's invitations until the owner decides otherwise. */
    public static final int USUAL = 5;

    /** Until the owner decides: no invitations. */
    public static final InvitationSettings DEFAULT = new InvitationSettings(List.of(), false, USUAL, USUAL, USUAL);

    public InvitationSettings {
        sessions = sessions == null ? List.of() : sessions.stream().distinct().toList();
        perCoachPerYear = perCoachPerYear == null ? USUAL : perCoachPerYear;
        perStaffPerYear = perStaffPerYear == null ? USUAL : perStaffPerYear;
        for (var limit : new int[]{perClientPerYear, perCoachPerYear, perStaffPerYear}) {
            if (limit < 1 || limit > MOST) throw CustomerProblem.InvitationLimitInvalid.toException(MOST).get();
        }
    }

    /** How many people one of this kind may invite in a calendar year; null: no limit. */
    public Integer perYear(Inviter.Kind kind) {
        return switch (kind) {
            case OWNER -> null;
            case STAFF -> perStaffPerYear;
            case COACH -> perCoachPerYear;
            case CUSTOMER -> perClientPerYear;
        };
    }
}
