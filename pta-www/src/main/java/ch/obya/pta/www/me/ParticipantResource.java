package ch.obya.pta.www.me;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.ResponseStatus;

import io.quarkus.oidc.OidcSession;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.www.Problems;
import ch.obya.pta.www.auth.Participant;

/**
 * The sign-up of a participant, after creating an account and checking its e-mail at the identity provider: the
 * profile pta-customer needs, then the account linked to the participant. A customer the agency already knows by this
 * (verified) e-mail is linked rather than created again.
 */
@Path("/me")
@Produces(MediaType.APPLICATION_JSON)
public class ParticipantResource {

    private static final Logger LOG = Logger.getLogger(ParticipantResource.class);

    static final Set<String> GENDERS = Set.of("FEMALE", "MALE");

    /** What pta-customer needs besides the account's names and e-mail. */
    public record NewParticipant(String salutation, LocalDate birth, String gender, String phone,
                                 CustomerClient.Address delivery) {
    }

    /** @param known whether the agency already knew the participant (linked to their record) */
    public record Linked(UUID participant, boolean known) {
    }

    @Inject
    Participant participant;

    @RestClient
    CustomerDirectory directory;

    @Inject
    KeycloakAccounts accounts;

    @Inject
    OidcSession session;

    /** Creates (or finds) the participant and links the signed-in account to it. */
    @POST
    @Path("/participant")
    @ResponseStatus(201)
    public Uni<Linked> signUp(NewParticipant input, @HeaderParam(Participant.REQUEST_HEADER) String requestHeader) {
        if (!participant.signedIn()) {
            throw Problems.problem(401, "Please sign in.");
        }
        if (!"1".equals(requestHeader)) {
            throw Problems.problem(403, "Missing " + Participant.REQUEST_HEADER + " header.");
        }
        if (participant.id().isPresent()) {
            throw Problems.problem(409, "Your account is already linked to a participant.");
        }
        var email = participant.email().orElseThrow(() -> Problems.problem(403, "Your account has no e-mail address."));
        if (!participant.emailVerified()) {
            throw Problems.problem(403, "Please confirm your e-mail address first: follow the link we sent you.");
        }
        var names = participant.names().orElseThrow(() -> Problems.problem(403, "Your account has no first and last name."));
        var checked = checked(input);
        return directory.byEmail("eq:" + email)
                .flatMap(found -> switch (found.size()) {
                    case 0 -> directory.create(newCustomer(checked, names, email)).map(ref -> new Linked(ref.id(), false));
                    case 1 -> known(found.getFirst().id().id());
                    default -> Uni.createFrom().failure(Problems.problem(409,
                            "Several participants have this e-mail address: please contact the agency."));
                })
                .call(linked -> accounts.link(participant.accountId(), linked.participant()))
                .invoke(linked -> LOG.infof("account %s linked to participant %s (%s)", participant.accountId(),
                        linked.participant(), linked.known() ? "known" : "new"))
                .onFailure().transform(f -> Problems.relay(f, status -> status == 400
                        ? "Please check your details: the birth date, the phone number and the address."
                        : null, "Signing up is temporarily unavailable. Please try again later."));
    }

    /**
     * Ends pta-www's own session (the identity provider's stays): the next sign-in, silent, brings a token with the
     * account's link to its participant.
     */
    @POST
    @Path("/session/refresh")
    @ResponseStatus(204)
    public Uni<Void> refresh(@HeaderParam(Participant.REQUEST_HEADER) String requestHeader) {
        if (!"1".equals(requestHeader)) {
            throw Problems.problem(403, "Missing " + Participant.REQUEST_HEADER + " header.");
        }
        return session.logout();
    }

    /** A customer the agency knows by this e-mail: linked, unless another account is linked to it already. */
    private Uni<Linked> known(UUID customer) {
        return accounts.linkedTo(customer).map(linked -> {
            if (linked.stream().anyMatch(a -> !a.id().equals(participant.accountId()))) {
                throw Problems.problem(409, "Another account is linked to your participant record: please contact the agency.");
            }
            return new Linked(customer, true);
        });
    }

    private static NewParticipant checked(NewParticipant input) {
        if (input == null || input.birth() == null || input.gender() == null || !GENDERS.contains(input.gender())
                || input.delivery() == null || blank(input.delivery().zip()) || blank(input.delivery().city())
                || blank(input.delivery().country())) {
            throw Problems.problem(400, "Please give your birth date, your gender and your address (postcode, town, country).");
        }
        if (!input.birth().isBefore(LocalDate.now())) {
            throw Problems.problem(400, "The birth date must be in the past.");
        }
        return input;
    }

    private static CustomerDirectory.NewCustomer newCustomer(NewParticipant p, String[] names, String email) {
        var d = p.delivery();
        return new CustomerDirectory.NewCustomer(
                blank(p.salutation()) ? null : p.salutation().trim(),
                new CustomerClient.Content(names[0].trim()), new CustomerClient.Content(names[1].trim()),
                new CustomerDirectory.Birth(p.birth()), p.gender(),
                new CustomerClient.Address(trim(d.streetNo()), d.zip().trim(), d.city().trim(), trim(d.region()), d.country().trim()),
                new CustomerClient.Email(email),
                blank(p.phone()) ? null : new CustomerClient.Phone(p.phone().trim()),
                "Signed up online");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static String trim(String value) {
        return blank(value) ? null : value.trim();
    }
}
