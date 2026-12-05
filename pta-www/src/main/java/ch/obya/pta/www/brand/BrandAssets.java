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

import ch.obya.pta.common.tenant.edge.CurrentBusiness;
import ch.obya.pta.common.tenant.edge.TenantRegistry;
import ch.obya.pta.common.tenant.edge.EdgeTenantResolver;

import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.mutiny.Uni;
import io.vertx.core.buffer.Buffer;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

/**
 * The brand's files at /brand/{file}: the business's own when it has the file (pta-tenant's, for a site serving the
 * business of its host; else {@link BrandConfig#assetsDir()}), else the built-in default (classpath {@code brand/}).
 * Only plain file names of known kinds are served.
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

    @Inject
    EdgeTenantResolver resolver;

    @Inject
    CurrentBusiness current;

    @Inject
    @RestClient
    TenantRegistry registry;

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

    /**
     * Stable names for pages elsewhere (the sign-in pages), whatever the business's files are: {@code /brand/logo} (SVG
     * first, else PNG) and {@code /brand/banner} (its first header picture).
     */
    static final Map<String, List<String>> ALIASES = Map.of(
            "logo", List.of("logo.svg", "logo.png"),
            "banner", java.util.stream.Stream.of("banner-1", "banner")
                    .flatMap(n -> java.util.stream.Stream.of("jpg", "webp", "png", "svg").map(ext -> n + "." + ext)).toList());

    private void serve(RoutingContext rc) {
        var name = rc.pathParam("file");
        if (ALIASES.containsKey(name)) {
            alias(rc, ALIASES.get(name));
            return;
        }
        if (!FILE_NAME.matcher(name).matches()) {
            rc.response().setStatusCode(404).end();
            return;
        }
        if (resolver.fixed().isPresent()) {
            send(rc, name, read(name), 3600);
            return;
        }
        // the business of the host: its own file from pta-tenant, else the default
        resolver.byHost(rc.request().host())
                .flatMap(business -> business.isPresent() && business.get().asset(name).isPresent()
                        ? registry.asset(business.get().id(), name).map(r -> Optional.of(r.getEntity()))
                        : Uni.createFrom().item(business.isPresent() ? builtIn(name) : Optional.<byte[]>empty()))
                .subscribe().with(content -> send(rc, name, content, 300), failure -> {
                    if (!rc.response().ended()) rc.response().setStatusCode(502).end();
                });
    }

    /** The first of the business's files among the candidates (its own; a business with none: 404). */
    private void alias(RoutingContext rc, List<String> candidates) {
        if (resolver.fixed().isPresent()) {
            var found = candidates.stream().filter(n -> own(n).isPresent() || builtIn(n).isPresent()).findFirst();
            send(rc, found.orElse(candidates.getFirst()), found.flatMap(this::read), 3600);
            return;
        }
        resolver.byHost(rc.request().host())
                .flatMap(business -> {
                    var found = business.flatMap(b -> candidates.stream().filter(n -> b.asset(n).isPresent()).findFirst());
                    return found.isEmpty() ? Uni.createFrom().item(new Object[]{candidates.getFirst(), Optional.<byte[]>empty()})
                            : registry.asset(business.get().id(), found.get())
                                    .map(r -> new Object[]{found.get(), Optional.of(r.getEntity())});
                })
                .subscribe().with(found -> {
                    @SuppressWarnings("unchecked") var content = (Optional<byte[]>) found[1];
                    send(rc, (String) found[0], content, 300);
                }, failure -> {
                    if (!rc.response().ended()) rc.response().setStatusCode(502).end();
                });
    }

    private static void send(RoutingContext rc, String name, Optional<byte[]> content, int maxAge) {
        if (content.isEmpty()) {
            rc.response().setStatusCode(404).end();
            return;
        }
        rc.response()
                .putHeader("Content-Type", TYPES.get(name.substring(name.lastIndexOf('.') + 1)))
                .putHeader("Cache-Control", "public, max-age=" + maxAge)
                .putHeader("X-Content-Type-Options", "nosniff")
                .end(Buffer.buffer(content.get()));
    }

    /**
     * The picture's width and height in pixels, read from its header (the image is not decoded); absent when unknown
     * (e.g. an SVG).
     */
    Optional<int[]> dimensions(String url) {
        var name = url.substring(url.lastIndexOf('/') + 1);
        var own = current.business().flatMap(b -> b.asset(name));
        if (own.isPresent()) {
            return own.get().width() == null ? Optional.empty() : Optional.of(new int[]{own.get().width(), own.get().height()});
        }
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
        var business = current.business();
        var own = business.isPresent() ? business.get().asset(name).isPresent() : own(name).isPresent();
        return own || getClass().getClassLoader().getResource("brand/" + name) != null;
    }

    /** The configured business's file (its assets folder), else the default. */
    private Optional<byte[]> read(String name) {
        try {
            var own = own(name);
            if (own.isPresent()) return Optional.of(Files.readAllBytes(own.get()));
        } catch (IOException e) {
            return Optional.empty();
        }
        return builtIn(name);
    }

    private Optional<byte[]> builtIn(String name) {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("brand/" + name)) {
            return in == null ? Optional.empty() : Optional.of(in.readAllBytes());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private Optional<Path> own(String name) {
        return config.assetsDir().map(Path::of).map(dir -> dir.resolve(name)).filter(Files::isRegularFile);
    }
}
