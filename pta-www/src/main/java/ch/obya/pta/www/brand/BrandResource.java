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
     * @param banners  the header's pictures, in their order (one, or several fading into each other)
     * @param bannerSeconds how long each of several banners stays
     */
    public record Brand(String name, Map<String, String> tagline, Map<String, String> subline, String currency,
                        String defaultLanguage, List<String> languages, Contact contact, List<Link> links,
                        String logo, String banner, String favicon, String messages, List<Banner> banners,
                        int bannerSeconds) {
    }

    /**
     * @param position the part kept in view (CSS background-position), absent: the theme's
     * @param width    the picture's size in pixels, to show it whole; absent when unknown
     */
    public record Banner(String url, String position, Integer width, Integer height) {
    }

    public record Contact(String place, String address, String email, String phone) {
    }

    public record Link(String label, String url) {
    }

    private static final List<String> BANNER_TYPES = List.of("jpg", "webp", "png", "svg");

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
                banners().stream().findFirst().map(Banner::url).orElse(null),
                assets.first(List.of("favicon.svg", "favicon.png", "favicon.ico")).orElse(null),
                assets.first(List.of("messages.json")).orElse(null),
                banners(),
                Math.max(3, config.bannerSeconds()));
    }

    /** The numbered banners (banner-1, banner-2...), else the single one, each with its position if given. */
    private List<Banner> banners() {
        var urls = assets.numbered("banner", BANNER_TYPES);
        if (urls.isEmpty()) urls = assets.first(BANNER_TYPES.stream().map(ext -> "banner." + ext).toList()).map(List::of).orElse(List.of());
        var positions = config.bannerPositions().orElse(List.of());
        var banners = new java.util.ArrayList<Banner>();
        for (int i = 0; i < urls.size(); i++) {
            var size = assets.dimensions(urls.get(i));
            banners.add(new Banner(urls.get(i), i < positions.size() ? positions.get(i).strip() : null,
                    size.map(s -> s[0]).orElse(null), size.map(s -> s[1]).orElse(null)));
        }
        return banners;
    }
}
