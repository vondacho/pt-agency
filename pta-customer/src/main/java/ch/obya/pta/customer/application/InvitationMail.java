package ch.obya.pta.customer.application;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Invitation;

/** Sends an invitation to its address. */
public interface InvitationMail {

    /** Completes once the mail server accepted it. {@code token} is the link's, kept nowhere else. */
    Uni<Void> send(Invitation invitation, String token, BusinessDirectory.Business business);
}
