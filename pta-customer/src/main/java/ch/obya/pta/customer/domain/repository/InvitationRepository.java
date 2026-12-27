package ch.obya.pta.customer.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.Invitation;
import ch.obya.pta.customer.domain.vo.InvitationSettings;

/** The current business's invitations and its settings for them. */
public interface InvitationRepository {

    /** Those not set by the owner yet: {@link InvitationSettings#DEFAULT}. */
    Uni<InvitationSettings> settings();

    Uni<Void> save(InvitationSettings settings);

    /** Null when the business sent none with this token. */
    Uni<Invitation> byToken(String tokenHash);

    /** Every invitation, the latest first. */
    Uni<List<Invitation>> all();

    /** Those a customer or someone working for the business sent, the latest first. */
    Uni<List<Invitation>> sentBy(String inviter);

    /** Those sent to the address. */
    Uni<List<Invitation>> sentTo(String addressKey);

    /** Those the customer registered with. */
    Uni<List<Invitation>> usedBy(UUID customer);

    Uni<Long> countSince(Instant from);

    /** False, and nothing written, when another with a link not cancelled nor used exists for the address. */
    Uni<Boolean> add(Invitation invitation);

    /**
     * Changes the invitation: when it changed meanwhile, {@code change} applies again to what it became. Null when the
     * business has none of this id.
     */
    Uni<Invitation> change(UUID id, UnaryOperator<Invitation> change);

    Uni<Void> remove(UUID id);

    /** Forgets, for every business, the addresses no longer needed ({@link Invitation#addressNeeded}); how many. */
    Uni<Integer> forgetAddresses(Instant now);
}
