package ch.obya.pta.training.application;

/** Not possible as things are now: what was asked is right in itself, and the message says what to do instead. */
public class Refused extends RuntimeException {

    public enum Reason {
        /** The profile is not the one that was read. */
        PROFILE_CHANGED("ProfileChanged"),
        /** Someone paid for it. */
        EXERCISE_SOLD("ExerciseSold"),
        /** A pack on offer holds it. */
        EXERCISE_ON_OFFER("ExerciseOnOffer"),
        /** Nothing is left of what was paid for: for good, the payment is to be given back. */
        NOTHING_LEFT("NothingLeft");

        private final String code;

        Reason(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    private final Reason reason;

    public Refused(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
