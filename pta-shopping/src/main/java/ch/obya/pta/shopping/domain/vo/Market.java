package ch.obya.pta.shopping.domain.vo;

import ch.obya.pta.shopping.domain.util.ArticleProblem;

/**
 * To whom a product, a digital product or a pack of exercises is offered.
 *
 * @param clients       to the business's own customers, in its shop, at the article's price
 * @param businessPrice to the other businesses, at this price; null: not offered to them (a pack never is here: they buy
 *                      it from pta-training's marketplace, which keeps its price)
 */
public record Market(boolean clients, Double businessPrice) {

    /** In the shop only: every article, until said otherwise. */
    public static final Market CLIENTS = new Market(true, null);

    public Market {
        if (businessPrice != null && !(businessPrice > 0)) throw ArticleProblem.MarketInvalid.toException(businessPrice).get();
    }

    /** What applies to an article so tagged: nothing but these three leaves the shop, nor goes to other businesses. */
    public Market of(java.util.Set<Tag> profile) {
        var pack = has(profile, Tag.Default.EXERCISES);
        var product = has(profile, Tag.Default.PRODUCT) || has(profile, Tag.Default.DIGITAL);
        return new Market(clients || !(pack || product), product ? businessPrice : null);
    }

    private static boolean has(java.util.Set<Tag> profile, Tag.Default tag) {
        return profile != null && profile.contains(tag.toTag());
    }
}
