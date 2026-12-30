package ch.obya.pta.customer.infrastructure;

import io.quarkus.runtime.annotations.RegisterForReflection;

/**
 * What Jackson reads and writes outside the REST endpoints (which Quarkus registers itself), by name (some are not
 * public): the documents stored as JSON (pta-storage), their nested classes and the domain types they hold, and the
 * messages kept or received as JSON. A native image keeps the reflection data of these classes only. A new document
 * class goes here too.
 */
@RegisterForReflection(classNames = {
        "ch.obya.pta.customer.domain.aggregate.Gift",
        "ch.obya.pta.customer.domain.aggregate.Gift$Item",
        "ch.obya.pta.customer.domain.aggregate.Gift$Status",
        "ch.obya.pta.customer.domain.aggregate.Invitation",
        "ch.obya.pta.customer.domain.aggregate.Invitation$Inviter",
        "ch.obya.pta.customer.domain.aggregate.Invitation$Inviter$Kind",
        "ch.obya.pta.customer.domain.aggregate.Invitation$Status",
        "ch.obya.pta.customer.domain.aggregate.News",
        "ch.obya.pta.customer.domain.aggregate.News$Kind",
        "ch.obya.pta.customer.domain.aggregate.News$Moment",
        "ch.obya.pta.customer.domain.aggregate.News$Paid",
        "ch.obya.pta.customer.domain.aggregate.News$Session",
        "ch.obya.pta.customer.domain.aggregate.News$Status",
        "ch.obya.pta.customer.domain.aggregate.Reward",
        "ch.obya.pta.customer.domain.aggregate.Reward$Kind",
        "ch.obya.pta.customer.domain.aggregate.Reward$Source",
        "ch.obya.pta.customer.domain.aggregate.Reward$Status",
        "ch.obya.pta.customer.domain.vo.InvitationSettings",
        "ch.obya.pta.customer.domain.vo.RewardSettings",
        "ch.obya.pta.customer.domain.entity.SubscriptionRequest$Status",
        "ch.obya.pta.customer.domain.vo.Person$Gender",
        "ch.obya.pta.customer.infrastructure.data.postgresql.CustomerDocument",
        "ch.obya.pta.customer.domain.vo.Closure$By",
        "ch.obya.pta.customer.domain.vo.Closure$Given",
        "ch.obya.pta.customer.infrastructure.data.postgresql.CustomerDocument$ClosureDocument",
        "ch.obya.pta.customer.infrastructure.data.postgresql.CustomerDocument$LostDocument",
        "ch.obya.pta.customer.infrastructure.data.postgresql.CustomerDocument$RequestDocument",
        "ch.obya.pta.customer.infrastructure.data.postgresql.CustomerDocument$SubscriptionDocument",
        "ch.obya.pta.customer.infrastructure.messaging.BookingEventsConsumer$BookingEvent",
        "ch.obya.pta.customer.infrastructure.messaging.ClientNewsConsumer$ClientNews"
})
public final class NativeReflection {

    private NativeReflection() {
    }
}
