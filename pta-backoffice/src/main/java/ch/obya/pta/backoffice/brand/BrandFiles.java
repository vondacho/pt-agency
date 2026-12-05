package ch.obya.pta.backoffice.brand;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.mutiny.Uni;
import io.vertx.core.buffer.Buffer;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

import ch.obya.pta.common.tenant.edge.Business;
import ch.obya.pta.common.tenant.edge.EdgeTenantResolver;
import ch.obya.pta.common.tenant.edge.TenantRegistry;

/**
 * The business's brand files the header is drawn with, as on its sign-in pages: {@code /brand/logo} (SVG first, else
 * PNG), {@code /brand/banner} (its first header picture) and {@code /brand/theme.css} (its colours, the header's
 * shade and the picture's position). Its own files in pta-tenant; 404 when it has none (initials, the platform's navy).
 */
@ApplicationScoped
public class BrandFiles {

    static final Map<String, List<String>> FILES = Map.of(
            "logo", List.of("logo.svg", "logo.png"),
            "banner", java.util.stream.Stream.of("banner-1", "banner")
                    .flatMap(n -> java.util.stream.Stream.of("jpg", "webp", "png", "svg").map(ext -> n + "." + ext)).toList(),
            "theme.css", List.of("theme.css"));
    private static final Map<String, String> TYPES = Map.of(
            "svg", "image/svg+xml", "png", "image/png", "jpg", "image/jpeg", "webp", "image/webp",
            "css", "text/css; charset=utf-8");

    @Inject
    EdgeTenantResolver resolver;

    @Inject
    @RestClient
    TenantRegistry registry;

    void register(@Observes Router router) {
        router.get("/brand/:file").handler(this::serve);
    }

    private void serve(RoutingContext rc) {
        var candidates = FILES.get(rc.pathParam("file"));
        if (candidates == null) {
            rc.response().setStatusCode(404).end();
            return;
        }
        business(rc.request().host())
                .flatMap(business -> {
                    var found = business.flatMap(b -> candidates.stream().filter(n -> b.asset(n).isPresent()).findFirst());
                    return found.isEmpty() ? Uni.createFrom().item(Optional.<File>empty())
                            : registry.asset(business.get().id(), found.get()).map(r -> Optional.of(new File(found.get(), r.getEntity())));
                })
                .subscribe().with(file -> {
                    if (file.isEmpty()) {
                        rc.response().setStatusCode(404).end();
                        return;
                    }
                    var name = file.get().name();
                    rc.response()
                            .putHeader("Content-Type", TYPES.get(name.substring(name.lastIndexOf('.') + 1)))
                            .putHeader("Cache-Control", "private, max-age=300")
                            .putHeader("X-Content-Type-Options", "nosniff")
                            .end(Buffer.buffer(file.get().content()));
                }, failure -> {
                    if (!rc.response().ended()) rc.response().setStatusCode(502).end();
                });
    }

    /** The business this portal serves: the fixed one, else the one of the host. */
    private Uni<Optional<Business>> business(String host) {
        var fixed = resolver.fixed();
        if (fixed.isPresent()) {
            return registry.tenant(fixed.get())
                    .flatMap(tenant -> registry.assets(tenant.id()).map(assets -> Optional.of(new Business(tenant, assets))));
        }
        return resolver.byHost(host);
    }

    private record File(String name, byte[] content) {
    }
}
