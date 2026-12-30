package ch.obya.pta.customer.application;

import java.time.Period;
import java.util.Map;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.customer.domain.vo.ArticleId;

/**
 * The terms under which a subscription article is sold (pta-shopping).
 */
public interface ArticleCatalogue {

    /**
     * @param duration how long a subscription to the article lasts
     * @param quota    the article's quota, if any: its maximum is the number of sessions included
     * @param name     the article's name
     * @param trial    an article to try the business (profile tag TRIAL): for newcomers only
     * @param session  a session (profile tag SESSION), not what gives access to some
     * @param giftable a subscription or a pass on sale to customers, no trial: may be offered to someone
     */
    record Terms(Period duration, Quota quota, String name, boolean trial, boolean session, boolean giftable) {
        public Terms(Period duration, Quota quota) {
            this(duration, quota, null, false, false, false);
        }

        /** Sessions included, 0 when unlimited. */
        public int credits() {
            return quota == null || quota.max() == null ? 0 : quota.max();
        }
    }

    /** Fails with {@code CustomerProblem.UnknownArticle} or {@code CustomerProblem.ServiceUnavailable}. */
    Uni<Terms> termsOf(ArticleId article);

    /**
     * What a client is told of a session.
     *
     * @param names             the article's name in its other languages
     * @param cancellationHours until how long before the start a booked seat can be given up; null: no limit
     */
    record SessionTerms(String name, Map<String, String> names, Integer cancellationHours) {
        public static final SessionTerms UNKNOWN = new SessionTerms(null, Map.of(), null);

        /** A session's title in the language, when it is the article's name; one of the session's own stays as written. */
        public String title(String title, String language) {
            return name != null && name.strip().equalsIgnoreCase(title.strip()) ? names.getOrDefault(language, title) : title;
        }
    }

    /** Fails like {@link #termsOf}. */
    Uni<SessionTerms> sessionOf(ArticleId article);
}
