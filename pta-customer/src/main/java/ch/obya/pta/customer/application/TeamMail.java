package ch.obya.pta.customer.application;

import java.util.Set;

import io.smallrye.mutiny.Uni;

/** Tells someone who has an account already that they work for one more business. */
public interface TeamMail {

    /** What they do for the business. */
    enum Role {COACH, STAFF}

    /** Completes once the mail server accepted it. */
    Uni<Void> send(String address, Set<Role> roles, BusinessDirectory.Business business);
}
