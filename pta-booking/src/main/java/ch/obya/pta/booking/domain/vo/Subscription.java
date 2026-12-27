package ch.obya.pta.booking.domain.vo;


import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;

@lombok.Builder(builderClassName = "Builder", toBuilder = true)
public record Subscription(SubscriptionId id,
                           ArticleId articleId,
                           Validity validity,
                           /* sessions left on a pass; null when unlimited */
                           Integer credits,
                           /* a free pass the business gave: for one session of the article, itself a session */
                           boolean offered) {

    public Subscription(SubscriptionId id, ArticleId articleId, Validity validity, Integer credits) {
        this(id, articleId, validity, credits, false);
    }

    public Subscription(SubscriptionId id, ArticleId articleId, Validity validity) {
        this(id, articleId, validity, null, false);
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
