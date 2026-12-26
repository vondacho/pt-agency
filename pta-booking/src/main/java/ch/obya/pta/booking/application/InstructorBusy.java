package ch.obya.pta.booking.application;

import java.util.List;

import ch.obya.pta.booking.domain.aggregate.Session;

/** An instructor already leads other sessions at the time of those to save: nothing is saved, the caller may insist. */
public class InstructorBusy extends RuntimeException {

    private final transient List<Session> clashes;

    public InstructorBusy(List<Session> clashes) {
        super("The instructor already leads %d session(s) at that time.".formatted(clashes.size()));
        this.clashes = clashes;
    }

    /** The sessions the instructor already leads then, in chronological order. */
    public List<Session> clashes() {
        return clashes;
    }
}
