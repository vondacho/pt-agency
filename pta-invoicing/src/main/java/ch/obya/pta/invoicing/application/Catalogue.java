package ch.obya.pta.invoicing.application;

import java.util.UUID;

import io.smallrye.mutiny.Uni;

/** Articles sold by the agency (pta-shopping). */
public interface Catalogue {

    /**
     * @param price   in the currency's major unit, absent when the article has no price
     * @param offered whether it is a subscription or a pass on sale today
     */
    record Article(UUID id, String name, Double price, boolean offered, java.util.Map<String, Double> formatPrices) {
        public Article(UUID id, String name, Double price, boolean offered) {
            this(id, name, price, offered, java.util.Map.of());
        }

        /** The session's price in a format, for a service booked as an appointment; null when not offered so. */
        public Double priceIn(String format) {
            return formatPrices == null ? null : formatPrices.get(format);
        }
    }

    /** The article; fails with {@code UnknownArticle} when it does not exist. */
    Uni<Article> article(UUID id);
}
