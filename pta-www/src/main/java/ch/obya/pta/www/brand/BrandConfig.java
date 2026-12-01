package ch.obya.pta.www.brand;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * The brand of this instance of the site: one deployment of the same modules per coach or studio, each with its own
 * name, texts, contact, languages and assets (logo, banner, favicon, colours). Set in {@code pta.brand.*}, e.g. from
 * environment variables ({@code PTA_BRAND_NAME}...).
 */
@ConfigMapping(prefix = "pta.brand")
public interface BrandConfig {

    /** The name shown in the header, the titles and the texts, e.g. "PT Agency". */
    @WithDefault("PT Agency")
    String name();

    /** The header's tagline per language (fr, en...); a missing language keeps the site's own words. */
    Map<String, String> tagline();

    /** The line under the tagline per language. */
    Map<String, String> subline();

    /**
     * The currency of the prices (ISO code), e.g. CHF or EUR: the catalogue's prices are in it, and pta-invoicing
     * charges it (its PTA_PAYMENT_CURRENCY must be the same).
     */
    @WithDefault("CHF")
    String currency();

    /** How long each banner stays, when the instance has several (banner-1, banner-2...), in seconds. */
    @WithDefault("6")
    int bannerSeconds();

    /**
     * The part of each banner kept in view, in their order (CSS background-position, e.g. "72% 34%"); a banner without
     * one: the theme's --banner-position.
     */
    Optional<List<String>> bannerPositions();

    /** The language of a visitor whose browser speaks none of {@link #languages()}. */
    @WithDefault("en")
    String defaultLanguage();

    /** The languages offered, in the order of the language switch. */
    @WithDefault("fr,en,es,pt,de")
    List<String> languages();

    Contact contact();

    /** Links shown in the footer, label → URL (e.g. Instagram). */
    Map<String, String> links();

    /**
     * A folder holding this instance's assets, served at /brand/: logo.svg|png, banner.jpg|png|webp|svg,
     * favicon.png|ico|svg, theme.css (colour overrides), messages.json (the site's words this instance says otherwise,
     * per language: {"fr": {"home": {"title": "..."}}}). A file it lacks comes from the built-in defaults.
     */
    Optional<String> assetsDir();

    interface Contact {
        /** The place clients come to, e.g. "PT Agency studio". */
        Optional<String> place();

        /** Its address, lines separated by "\n". */
        Optional<String> address();

        Optional<String> email();

        Optional<String> phone();
    }
}
