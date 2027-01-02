package ch.obya.pta.customer.application;

import java.util.Set;

import io.smallrye.mutiny.Uni;

/** Tells someone who has an account already that they work for one more business, and what was done to their account. */
public interface TeamMail {

    /** What they do for the business. */
    enum Role {COACH, STAFF}

    /** Completes once the mail server accepted it. */
    Uni<Void> send(String address, Set<Role> roles, BusinessDirectory.Business business);

    /**
     * Their second factor was removed. Completes once the mail server accepted it.
     *
     * @param language one of the business's
     */
    Uni<Void> factorRemoved(String address, String language, BusinessDirectory.Business business);
}
