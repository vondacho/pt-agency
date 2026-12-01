package ch.obya.pta.booking.domain.vo;


import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;

@lombok.Builder(builderClassName = "Builder", toBuilder = true)
public record Subscription(SubscriptionId id,
                           ArticleId articleId,
                           Validity validity,
                           /* sessions left on a pass; null when unlimited */
                           Integer credits) {

    public Subscription(SubscriptionId id, ArticleId articleId, Validity validity) {
        this(id, articleId, validity, null);
    }

    /** Whether it can still pay for a session: unlimited, or a session left. */
    public boolean hasCredit() {
        return credits == null || credits > 0;
    }

    public Subscription {
        ifNullThrow(id, CommonProblem.AttributeNotNull.toException("Subscription.id"));
        ifNullThrow(articleId, CommonProblem.AttributeNotNull.toException("Subscription.articleId"));
        ifNullThrow(validity, CommonProblem.AttributeNotNull.toException("Subscription.validity"));
    }
}
