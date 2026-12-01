package ch.obya.pta.booking.domain.event;

import java.time.Instant;

import ch.obya.pta.booking.domain.vo.ParticipantId;
import ch.obya.pta.booking.domain.vo.SessionId;
import ch.obya.pta.common.domain.event.Event;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static java.util.Optional.ofNullable;

/** A booking paid online was cancelled in time: its payment ({@code payment}, pta-invoicing's order) is refunded. */
public record PaidBookingCancelled(SessionId session, ParticipantId participant, String payment, Instant timestamp) implements Event {
    public PaidBookingCancelled {
        ifNullThrow(session, CommonProblem.AttributeNotNull.toException("PaidBookingCancelled.session"));
        ifNullThrow(participant, CommonProblem.AttributeNotNull.toException("PaidBookingCancelled.participant"));
        ifNullThrow(payment, CommonProblem.AttributeNotNull.toException("PaidBookingCancelled.payment"));
        timestamp = ofNullable(timestamp).orElseGet(Instant::now);
    }

    public PaidBookingCancelled(SessionId session, ParticipantId participant, String payment) {
        this(session, participant, payment, null);
    }
}
