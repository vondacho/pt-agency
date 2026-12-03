package ch.obya.pta.workspace.agenda;

import java.util.Optional;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.quarkus.security.identity.SecurityIdentity;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.Problems;

/**
 * The signed-in coach as an instructor of the request's business: pta-booking's instructor naming their platform
 * account (the token's subject), the same account in every business they work for. Asked once per request.
 */
@RequestScoped
public class Coach {

    @Inject
    SecurityIdentity identity;

    @Inject
    @RestClient
    BookingClient booking;

    private Uni<Optional<BookingClient.Instructor>> instructor;

    /** The signed-in account's subject; empty without a token. */
    public Optional<String> account() {
        return identity.getPrincipal() instanceof JsonWebToken token ? Optional.ofNullable(token.getSubject()) : Optional.empty();
    }

    /** The instructor the coach is in this business; empty when they do not work for it. */
    public Uni<Optional<BookingClient.Instructor>> instructor() {
        if (instructor == null) {
            var account = account();
            instructor = account.isEmpty() ? Uni.createFrom().item(Optional.empty())
                    : booking.instructors(account.get())
                            .map(list -> list.stream().findFirst())
                            .onFailure().transform(f -> Problems.relay(f, "Your agenda is temporarily unavailable."))
                            .memoize().indefinitely();
        }
        return instructor;
    }
}
