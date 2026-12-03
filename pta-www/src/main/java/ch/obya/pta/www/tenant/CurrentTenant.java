package ch.obya.pta.www.tenant;

import java.util.Optional;

import jakarta.enterprise.context.RequestScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

/** The business of the request being served, and the address its participants reach the site at. */
@RequestScoped
public class CurrentTenant {

    @ConfigProperty(name = "pta.www.public-url")
    String configuredUrl;

    private String id;
    private Business business;
    private String origin;

    void fixed(String id) {
        this.id = id;
    }

    void byHost(Business business, String origin) {
        this.id = business.id();
        this.business = business;
        this.origin = origin;
    }

    /** The business's slug, as the services know it; empty outside a request to a business's site. */
    public Optional<String> id() {
        return Optional.ofNullable(id);
    }

    /** The business as pta-tenant registers it; empty when this site serves a fixed one (brand from configuration). */
    public Optional<Business> business() {
        return Optional.ofNullable(business);
    }

    /** Where participants reach the site (e.g. for Stripe to send them back), without a trailing slash. */
    public String publicUrl() {
        var url = origin != null ? origin : configuredUrl;
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
