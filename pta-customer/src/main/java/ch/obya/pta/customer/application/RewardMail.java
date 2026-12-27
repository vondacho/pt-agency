package ch.obya.pta.customer.application;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Reward;

/** Tells a client the reward they earned. */
public interface RewardMail {

    /** Completes once the mail server accepted it. */
    Uni<Void> send(Reward reward, String address, BusinessDirectory.Business business);
}
