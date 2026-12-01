package ch.obya.pta.www.brand;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import io.vertx.core.buffer.Buffer;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

/**
 * The instance's assets at /brand/{file}: from {@link BrandConfig#assetsDir()} when it holds the file, else the
 * built-in default (classpath {@code brand/}). Only plain file names of known kinds are served.
 */
@ApplicationScoped
public class BrandAssets {

    static final Pattern FILE_NAME = Pattern.compile("^[a-z0-9][a-z0-9_-]*\\.(svg|png|jpg|webp|ico|css|json)$");
    private static final Map<String, String> TYPES = Map.of(
            "svg", "image/svg+xml", "png", "image/png", "jpg", "image/jpeg", "webp", "image/webp",
            "ico", "image/x-icon", "css", "text/css; charset=utf-8",
            "json", "application/json");

    @Inject
    BrandConfig config;

    void register(@Observes Router router) {
        router.get("/brand/:file").handler(this::serve);
    }

    /** The URLs of the numbered files (banner-1, banner-2...) this instance has, in their order. */
    List<String> numbered(String name, List<String> extensions) {
        var urls = new java.util.ArrayList<String>();
        for (int i = 1; i <= 9; i++) {
            var n = i;
            first(extensions.stream().map(ext -> name + "-" + n + "." + ext).toList()).ifPresent(urls::add);
        }
        return urls;
    }

    /** The URL of the first of the files this instance has (its own or a default), if any. */
    Optional<String> first(List<String> candidates) {
        return candidates.stream().filter(this::exists).findFirst().map(name -> "/brand/" + name);
    }

    private void serve(RoutingContext rc) {
        var name = rc.pathParam("file");
        var content = FILE_NAME.matcher(name).matches() ? read(name) : Optional.<byte[]>empty();
        if (content.isEmpty()) {
            rc.response().setStatusCode(404).end();
            return;
        }
        rc.response()
                .putHeader("Content-Type", TYPES.get(name.substring(name.lastIndexOf('.') + 1)))
                .putHeader("Cache-Control", "public, max-age=3600")
                .putHeader("X-Content-Type-Options", "nosniff")
                .end(Buffer.buffer(content.get()));
    }

    /**
     * The picture's width and height in pixels, read from its header (the image is not decoded); absent when unknown
     * (e.g. an SVG).
     */
    Optional<int[]> dimensions(String url) {
        var name = url.substring(url.lastIndexOf('/') + 1);
        return read(name).flatMap(bytes -> {
            try (var input = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes))) {
                var readers = javax.imageio.ImageIO.getImageReaders(input);
                if (!readers.hasNext()) return Optional.empty();
                var reader = readers.next();
                try {
                    reader.setInput(input, true, true);
                    return Optional.of(new int[]{reader.getWidth(0), reader.getHeight(0)});
                } finally {
                    reader.dispose();
                }
            } catch (IOException | RuntimeException e) {
                return Optional.empty();
            }
        });
    }

    private boolean exists(String name) {
        return own(name).isPresent() || getClass().getClassLoader().getResource("brand/" + name) != null;
    }

    private Optional<byte[]> read(String name) {
        try {
            var own = own(name);
            if (own.isPresent()) return Optional.of(Files.readAllBytes(own.get()));
            try (InputStream in = getClass().getClassLoader().getResourceAsStream("brand/" + name)) {
                return in == null ? Optional.empty() : Optional.of(in.readAllBytes());
            }
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private Optional<Path> own(String name) {
        return config.assetsDir().map(Path::of).map(dir -> dir.resolve(name)).filter(Files::isRegularFile);
    }
}
