package ch.obya.pta.customer.application;

import java.util.Locale;
import java.util.Set;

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
        var address = new EmailAddress(emailAddress == null ? "" : emailAddress.strip().toLowerCase(Locale.ROOT)).checked().address();
        return directory.current().flatMap(business -> business.demo()
                ? Uni.createFrom().<Void>failure(CustomerProblem.EmailNotSent.toException().get())
                : mail.send(address, roles, business)
                        // never the address in the log
                        .onFailure().invoke(f -> LOG.errorf("A welcome to the team could not be sent: %s", f))
                        .onFailure().transform(f -> CustomerProblem.EmailNotSent.toException().get()));
    }
}
