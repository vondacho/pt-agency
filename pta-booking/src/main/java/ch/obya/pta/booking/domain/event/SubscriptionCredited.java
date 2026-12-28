package ch.obya.pta.booking.domain.event;


import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.booking.domain.vo.SubscriptionId;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.domain.util.CommonProblem;

import java.time.Instant;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static java.util.Optional.ofNullable;

/**
 * About a booking of {@code session}: the subscription paying for it (charged) or given it back (credited).
 *
 * @param byBusiness the business cancelled the session, and the participant lost their seat in it
 */
public record SubscriptionCredited(SessionId session, SubscriptionId subscription, ParticipantId participant, boolean byBusiness, Instant timestamp) implements Event {
    public SubscriptionCredited {
        ifNullThrow(session, CommonProblem.AttributeNotNull.toException("SubscriptionCredited.session"));
        ifNullThrow(subscription, CommonProblem.AttributeNotNull.toException("SubscriptionCredited.subscription"));
        ifNullThrow(participant, CommonProblem.AttributeNotNull.toException("SubscriptionCredited.participant"));
        timestamp = ofNullable(timestamp).orElseGet(Instant::now);
    }

    public SubscriptionCredited(SessionId session, SubscriptionId subscription, ParticipantId participant) {
        this(session, subscription, participant, false);
    }

    public SubscriptionCredited(SessionId session, SubscriptionId subscription, ParticipantId participant, boolean byBusiness) {
        this(session, subscription, participant, byBusiness, null);
    }
}
