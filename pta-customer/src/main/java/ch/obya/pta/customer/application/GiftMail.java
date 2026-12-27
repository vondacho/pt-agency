package ch.obya.pta.customer.application;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Gift;

/** Sends a gift to its address. */
public interface GiftMail {

    /** Completes once the mail server accepted it. {@code token} is the link's, kept nowhere else. */
    Uni<Void> send(Gift gift, String token, BusinessDirectory.Business business);
}
