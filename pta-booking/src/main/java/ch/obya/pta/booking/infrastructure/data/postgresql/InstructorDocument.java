package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.util.UUID;

import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;

/** An instructor leading sessions; its id is the instructor's (a UUID, as a string). */
public class InstructorDocument {
    public String id;
    /** The business, for seeds: never stored in the document (the row's). */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String tenantId;
    public String name;
    public String bio;
    /** the coach's account on the platform (the identity provider's subject), the same in every business they work for */
    public String account;
    /** set once they no longer work for the business */
    public Boolean left;
    /** the account they had when they left: they are found again when they come back */
    public String formerAccount;

    public Instructor toDomain() {
        return new Instructor(new InstructorId(UUID.fromString(id)), name, bio, Boolean.TRUE.equals(left));
    }
}
