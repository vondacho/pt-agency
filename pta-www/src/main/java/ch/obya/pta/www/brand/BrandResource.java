package ch.obya.pta.www.brand;

import java.util.List;
import java.util.Map;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** The instance's brand, for the SPA: read once, before it starts. Public. */
@Path("/brand")
@Produces(MediaType.APPLICATION_JSON)
public class BrandResource {

    /**
     * @param logo   URL of the logo, absent: the brand's initials are shown
     * @param banner   URL of the header's picture
     * @param messages URL of the instance's own wording, absent: the site's
     */
    public record Brand(String name, Map<String, String> tagline, Map<String, String> subline, String currency,
                        String defaultLanguage, List<String> languages, Contact contact, List<Link> links,
                        String logo, String banner, String favicon, String messages) {
    }

    public record Contact(String place, String address, String email, String phone) {
    }

    public record Link(String label, String url) {
    }

    @Inject
    BrandConfig config;

    @Inject
    BrandAssets assets;

    @GET
    public Brand brand() {
        var contact = config.contact();
        return new Brand(
                config.name(),
                config.tagline(),
                config.subline(),
                config.currency().toUpperCase(java.util.Locale.ROOT),
                config.defaultLanguage(),
                config.languages(),
                new Contact(contact.place().orElse(null), contact.address().orElse(null),
                        contact.email().orElse(null), contact.phone().orElse(null)),
                config.links().entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .map(e -> new Link(e.getKey(), e.getValue())).toList(),
                assets.first(List.of("logo.svg", "logo.png")).orElse(null),
                assets.first(List.of("banner.jpg", "banner.webp", "banner.png", "banner.svg")).orElse(null),
                assets.first(List.of("favicon.svg", "favicon.png", "favicon.ico")).orElse(null),
                assets.first(List.of("messages.json")).orElse(null));
    }
}
