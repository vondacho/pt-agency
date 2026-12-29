package ch.obya.pta.booking.domain.vo;

import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifEmptyThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;

/**
 * An instructor leading sessions.
 *
 * @param bio  a short presentation for participants
 * @param left no longer works for the business: they keep their name on the sessions they led, and lead no other
 */
public record Instructor(InstructorId id, String name, String bio, boolean left) {
    public Instructor(InstructorId id, String name, String bio) {
        this(id, name, bio, false);
    }

    public Instructor {
        ifNullThrow(id, CommonProblem.AttributeNotNull.toException("Instructor.id"));
        ifNullThrow(name, CommonProblem.AttributeNotNull.toException("Instructor.name"));
        ifEmptyThrow(name, CommonProblem.AttributeNotEmpty.toException("Instructor.name"));
    }
}
