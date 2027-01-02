package ch.obya.pta.customer.application;

import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import jakarta.enterprise.context.ApplicationScoped;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.util.CustomerProblem;
import ch.obya.pta.customer.domain.vo.EmailAddress;
import lombok.RequiredArgsConstructor;
import org.jboss.logging.Logger;

/** The e-mails to who works for the business. Who they are is kept at the identity provider, not here. */
@ApplicationScoped
@RequiredArgsConstructor
public class TeamService {

    private static final Logger LOG = Logger.getLogger(TeamService.class);

    private final BusinessDirectory directory;
    private final TeamMail mail;

    /** Welcomes someone who has an account already; {@code EmailNotSent} when it did not leave. */
    public Uni<Void> welcome(String emailAddress, Set<TeamMail.Role> roles) {
        var address = checked(emailAddress);
        return tell("A welcome to the team", business -> mail.send(address, roles, business));
    }

    /**
     * Tells someone, of the team or a client, that the second factor of their account was removed: whoever lost their
     * phone asked for it, or somebody passed for them. {@code EmailNotSent} when it did not leave.
     *
     * @param language what they read, when it is known and the business speaks it; else the business's own
     */
    public Uni<Void> factorRemoved(String emailAddress, String language) {
        var address = checked(emailAddress);
        return tell("The news of a second factor removed", business -> mail.factorRemoved(address,
                language != null && business.languages().contains(language) ? language : business.defaultLanguage(), business));
    }

    private static String checked(String emailAddress) {
        return new EmailAddress(emailAddress == null ? "" : emailAddress.strip().toLowerCase(Locale.ROOT)).checked().address();
    }

    private Uni<Void> tell(String what, Function<BusinessDirectory.Business, Uni<Void>> send) {
        return directory.current().flatMap(business -> business.demo()
                ? Uni.createFrom().<Void>failure(CustomerProblem.EmailNotSent.toException().get())
                : send.apply(business)
                        // never the address in the log
                        .onFailure().invoke(f -> LOG.errorf("%s could not be sent: %s", what, f))
                        .onFailure().transform(f -> CustomerProblem.EmailNotSent.toException().get()));
    }
}
