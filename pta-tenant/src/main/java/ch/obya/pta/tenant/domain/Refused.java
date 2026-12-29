package ch.obya.pta.tenant.domain;

/** What a business or its brand cannot be. The code tells the portals what it is about, for them to say it in their languages. */
public class Refused extends IllegalArgumentException {

    private final String code;

    public Refused(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
