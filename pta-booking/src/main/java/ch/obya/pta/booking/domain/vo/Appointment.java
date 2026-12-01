package ch.obya.pta.booking.domain.vo;

import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * What makes a session an appointment: booked by a client in a free slot of the coach, rather than scheduled.
 *
 * @param people     how many train together (the client and up to three companions)
 * @param meetingUrl the video room of a remote appointment
 * @param heldFor    while the client pays for it: who; it is booked once paid
 * @param heldUntil  until when the slot is kept for them; past it, the slot is free again if nobody booked it
 */
public record Appointment(Format format, int people, String meetingUrl, ParticipantId heldFor, java.time.Instant heldUntil) {
    public Appointment {
        ifNullThrow(format, CommonProblem.AttributeNotNull.toException("Appointment.format"));
        ifThrow(() -> people < 1, CommonProblem.AttributeNotNull.toException("Appointment.people"));
    }

    public Appointment(Format format, int people, String meetingUrl) {
        this(format, people, meetingUrl, null, null);
    }

    /** Whether it is a hold for a client paying for it. */
    public boolean isHold() {
        return heldFor != null;
    }
}
