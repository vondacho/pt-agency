package ch.obya.pta.acceptance;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.BusinessDirectory.Business;
import ch.obya.pta.customer.infrastructure.mail.ClosureMailer;

/** The mail server as it is for the closing of an account, but when it refuses every e-mail. */
@Alternative
@Priority(1)
@ApplicationScoped
public class ClosureMailServer extends ClosureMailer {

    static volatile boolean refuses;

    @Override
    public Uni<Void> send(Letter letter, String address, Business business) {
        return refuses ? Uni.createFrom().failure(new IllegalStateException("451 try again later")) : super.send(letter, address, business);
    }
}
