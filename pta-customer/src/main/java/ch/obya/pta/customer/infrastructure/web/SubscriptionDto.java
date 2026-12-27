package ch.obya.pta.customer.infrastructure.web;

import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.customer.domain.entity.Subscription;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.SubscriptionId;

public record SubscriptionDto(
    SubscriptionId id,
    ArticleId articleId,
    Validity validity,
    Quota quota,
    Integer credits,
    /* a free pass, for one session of the article */
    boolean offered,
    /* earned by bringing a new client */
    boolean reward) {

    public static SubscriptionDto from(Subscription subscription) {
        var state = subscription.state();
        return new SubscriptionDto(
                subscription.id(),
                subscription.articleId(),
                state.validity(),
                state.quota(),
                state.credits(),
                subscription.offered(),
                subscription.reward()
        );
    }
}
