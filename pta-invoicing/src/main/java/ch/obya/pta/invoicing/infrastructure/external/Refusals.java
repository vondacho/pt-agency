package ch.obya.pta.invoicing.infrastructure.external;

import java.util.regex.Pattern;

import jakarta.ws.rs.WebApplicationException;

import ch.obya.pta.invoicing.application.CustomerAccounts.Activation;

/** Why a service did not give what was paid for: it refused, for good, or it is to be asked again. */
final class Refusals {

    private static final Pattern CODE = Pattern.compile("\"code\"\\s*:\\s*\"(\\w+)\"");

    private Refusals() {
    }

    /**
     * Refused for good (the payment is then given back): not found (404), held or taken already (409), not possible
     * (422). Anything else (no answer, an error of theirs or of ours, a concurrent change) may pass: asked again.
     */
    static Activation.Failed failed(String service, Throwable f) {
        if (!(f instanceof WebApplicationException e)) return new Activation.Failed(service + ": " + f.getMessage(), true);
        var status = e.getResponse().getStatus();
        var code = code(e);
        var refused = (status == 404 || status == 409 || status == 422) && !"ConcurrentModification".equals(code);
        return new Activation.Failed((service + " " + status + " " + code).strip(), !refused);
    }

    private static String code(WebApplicationException e) {
        try {
            var body = e.getResponse().readEntity(String.class);
            var code = CODE.matcher(body == null ? "" : body);
            return code.find() ? code.group(1) : "";
        } catch (RuntimeException unreadable) {
            return "";
        }
    }
}
