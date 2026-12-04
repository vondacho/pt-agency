package ch.obya.pta.common.tenant.edge;

import java.util.Optional;

import jakarta.enterprise.context.RequestScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * The business of the request a portal serves, as pta-tenant registers it, and the address the portal was reached at.
 * Its slug is the request's tenant ({@link ch.obya.pta.common.tenant.TenantContext}).
 */
@RequestScoped
public class CurrentBusiness {

    @ConfigProperty(name = "pta.portal.public-url")
    Optional<String> configuredUrl;

    /** The portal's languages when the business has none of its own (or serves a fixed one, unregistered). */
    @ConfigProperty(name = "pta.portal.languages", defaultValue = "fr,en,de,es,pt")
    java.util.List<String> configuredLanguages;

    @ConfigProperty(name = "pta.portal.default-language", defaultValue = "en")
    String configuredDefault;

    /** @param languages the languages offered, in the order of the language switch */
    public record Languages(java.util.List<String> languages, String defaultLanguage) {
    }

    private Business business;
    private String origin;

    void byHost(Business business, String origin) {
        this.business = business;
        this.origin = origin;
    }

    /**
     * The languages the portal speaks for the business: those of its brand in pta-tenant, else
     * {@code pta.portal.languages} and {@code pta.portal.default-language}.
     */
    public Languages languages() {
        var brand = business().map(b -> b.tenant().brand());
        var own = brand.map(TenantRegistry.Brand::languages).filter(l -> l != null && !l.isEmpty());
        if (own.isPresent()) {
            var preferred = brand.map(TenantRegistry.Brand::defaultLanguage).filter(own.get()::contains).orElse(own.get().getFirst());
            return new Languages(own.get(), preferred);
        }
        var preferred = configuredLanguages.contains(configuredDefault) ? configuredDefault : configuredLanguages.getFirst();
        return new Languages(configuredLanguages, preferred);
    }

    /** The business as pta-tenant registers it; empty when the portal serves a fixed one ({@code pta.tenant}). */
    public Optional<Business> business() {
        return Optional.ofNullable(business);
    }

    /**
     * Where users reach the portal (e.g. for Stripe to send them back), without a trailing slash: the address of the
     * request, else {@code pta.portal.public-url}.
     */
    public String publicUrl() {
        var url = origin != null ? origin : configuredUrl.orElseThrow(
                () -> new IllegalStateException("pta.portal.public-url is not set"));
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
