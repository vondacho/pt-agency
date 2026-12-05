package ch.obya.pta.training.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A training programme of a business: for a client (assigned, they see it on the site) or a template to copy for
 * clients. Its sessions (e.g. "A — lower body") repeat over its weeks; each lists exercises of the library with what to
 * do. Exercises are referenced, not copied: a change in the library reaches the programmes.
 *
 * @param customer the client's; {@code null} for a template
 * @param weeks    how many weeks it lasts
 * @param author   the coach who built it (their account)
 */
public record Program(UUID id, UUID customer, String title, String notes, int weeks, LocalDate start,
                      Status status, List<Session> sessions, String author, Instant updatedAt) {

    /** A draft is the coach's; an assigned programme is the client's to follow; an archived one is past. */
    public enum Status {DRAFT, ASSIGNED, ARCHIVED}

    public record Session(String name, String notes, List<Block> blocks) {
        public Session {
            name = text(name, "A session's name", 80, true);
            notes = text(notes, "A session's notes", 1000, false);
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
            if (blocks.size() > 30) throw new IllegalArgumentException("At most 30 exercises per session.");
        }
    }

    /**
     * An exercise and what to do: sets of reps, or of seconds (held, or done for that long).
     *
     * @param load  e.g. "12 kg", "body weight", "RPE 7"
     * @param tempo e.g. "3-1-1"
     */
    public record Block(UUID exercise, int sets, Integer reps, Integer seconds, String load, String tempo,
                        Integer restSeconds, String notes) {
        public Block {
            if (exercise == null) throw new IllegalArgumentException("Each block names its exercise.");
            if (sets < 1 || sets > 20) throw new IllegalArgumentException("Between 1 and 20 sets.");
            if ((reps == null) == (seconds == null)) throw new IllegalArgumentException("A block is reps or seconds, one of them.");
            if (reps != null && (reps < 1 || reps > 100)) throw new IllegalArgumentException("Between 1 and 100 reps.");
            if (seconds != null && (seconds < 5 || seconds > 3600)) throw new IllegalArgumentException("Between 5 seconds and an hour.");
            if (restSeconds != null && (restSeconds < 0 || restSeconds > 900)) throw new IllegalArgumentException("A rest of at most 15 minutes.");
            load = text(load, "A load", 40, false);
            tempo = text(tempo, "A tempo", 20, false);
            notes = text(notes, "A block's notes", 500, false);
        }
    }

    public Program {
        if (id == null) throw new IllegalArgumentException("A programme has an id.");
        title = text(title, "A programme's title", 120, true);
        notes = text(notes, "A programme's notes", 4000, false);
        if (weeks < 1 || weeks > 52) throw new IllegalArgumentException("Between 1 and 52 weeks.");
        status = status == null ? Status.DRAFT : status;
        sessions = sessions == null ? List.of() : List.copyOf(sessions);
        if (sessions.size() > 14) throw new IllegalArgumentException("At most 14 sessions.");
        if (customer == null && status != Status.DRAFT) throw new IllegalArgumentException("A template is not assigned: copy it for a client.");
        if (status == Status.ASSIGNED && sessions.stream().allMatch(s -> s.blocks().isEmpty())) {
            throw new IllegalArgumentException("A programme to follow has exercises.");
        }
    }

    public boolean template() {
        return customer == null;
    }

    /** Every exercise it names. */
    public List<UUID> exercises() {
        return sessions.stream().flatMap(s -> s.blocks().stream()).map(Block::exercise).distinct().toList();
    }

    private static String text(String value, String what, int max, boolean required) {
        if (value == null || value.isBlank()) {
            if (required) throw new IllegalArgumentException(what + " is required.");
            return null;
        }
        if (value.length() > max) throw new IllegalArgumentException("%s is at most %d characters.".formatted(what, max));
        return value.strip();
    }
}
