package ch.obya.pta.tenant.domain;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A file of a business's brand, served by its portals at {@code /brand/{name}}: logo, banners, favicon, theme.css
 * (colour overrides), messages.json (its own wording).
 *
 * @param width  a picture's size in pixels, read when stored; absent for other files and SVG
 */
public record Asset(String name, String contentType, long size, Integer width, Integer height) {

    public static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9_-]*\\.(svg|png|jpg|webp|ico|css|json)$");
    private static final Map<String, String> TYPES = Map.of(
            "svg", "image/svg+xml", "png", "image/png", "jpg", "image/jpeg", "webp", "image/webp",
            "ico", "image/x-icon", "css", "text/css; charset=utf-8", "json", "application/json");

    /** The content type of a file name, if it is one a brand may have. */
    public static Optional<String> typeOf(String name) {
        return name != null && NAME.matcher(name).matches()
                ? Optional.of(TYPES.get(name.substring(name.lastIndexOf('.') + 1)))
                : Optional.empty();
    }

    /** A file and its content. */
    public record Content(Asset asset, byte[] bytes) {
    }
}
