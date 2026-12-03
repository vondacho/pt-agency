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

    private Business business;
    private String origin;

    void byHost(Business business, String origin) {
        this.business = business;
        this.origin = origin;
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
