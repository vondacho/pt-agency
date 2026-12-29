package ch.obya.pta.tenant.application;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.tenant.domain.Asset;
import ch.obya.pta.tenant.domain.Refused;
import ch.obya.pta.tenant.domain.Tenant;

/** The businesses on the platform: registered by the platform's operator, found by the portals by their host. */
@ApplicationScoped
public class TenantRegistry {

    @Inject
    TenantStore store;

    @Inject
    ObjectMapper json;

    public Uni<List<Tenant>> all() {
        return store.findAll();
    }

    /** The tenant, or a null item. */
    public Uni<Tenant> one(String id) {
        return store.findOne(id);
    }

    /** The tenant a portal serves at a host (its port aside), or a null item. */
    public Uni<Tenant> byHost(String host, Tenant.Portal portal) {
        return store.findByHost(host, portal);
    }

    /** A tenant as saved, with its new version; created: registered just now. */
    public record Saved(Tenant tenant, boolean created) {
    }

    /**
     * Registers or changes the tenant. One sent with a version is refused when another change came since
     * ({@link TenantStore.Outdated}); without, it replaces what is there.
     *
     * @param demo whether it is a demo business: chosen when registered, never changed ({@link DemoFixed}); null: as it is
     */
    public Uni<Saved> save(Tenant tenant, Boolean demo) {
        tenant.checked();
        return Uni.createFrom().deferred(() -> store.findOne(tenant.id()).flatMap(there -> {
                    var at = there == null ? 0L : there.version();
                    if (tenant.version() != null && tenant.version() != at) return Uni.createFrom().failure(new TenantStore.Outdated(tenant.id()));
                    if (there != null && demo != null && demo != there.demo()) return Uni.createFrom().failure(new DemoFixed(there));
                    var kept = tenant.withDemo(there == null ? Boolean.TRUE.equals(demo) : there.demo()).withVersion(at);
                    return store.save(kept).map(created -> new Saved(kept.withVersion(at + 1), created));
                }))
                // sent without a version, it does not mind who came in between
                .onFailure(f -> f instanceof TenantStore.Outdated && tenant.version() == null).retry().atMost(10)
                .onFailure(TenantStore.HostTaken.class).recoverWithUni(f -> taken(tenant, f));
    }

    /** Says which of its hosts is another's. */
    private Uni<Saved> taken(Tenant tenant, Throwable failure) {
        return Multi.createFrom().iterable(tenant.hosts())
                .onItem().transformToUniAndConcatenate(h -> store.findByHost(h.host(), h.portal())
                        .map(t -> t == null || t.id().equals(tenant.id()) ? "" : "%s (%s)".formatted(h.host(), h.portal())))
                .filter(h -> !h.isEmpty()).collect().asList()
                .flatMap(hosts -> Uni.createFrom().failure(hosts.isEmpty() ? failure
                        : new TenantStore.HostTaken("Already the address of another business: %s.".formatted(String.join(", ", hosts)), hosts)));
    }

    public Uni<List<Asset>> assets(String tenant) {
        return store.assetsOf(tenant);
    }

    /** The file with its content, or a null item. */
    public Uni<Asset.Content> asset(String tenant, String name) {
        return store.asset(tenant, name);
    }

    /** Stores a brand file of a registered tenant; a null item when the tenant is unknown. */
    public Uni<Asset> saveAsset(String tenant, String name, byte[] bytes) {
        if (Asset.typeOf(name).isEmpty()) {
            return Uni.createFrom().failure(new IllegalArgumentException("%s is not a brand file name".formatted(name)));
        }
        if (!Asset.isWhatItSays(name, bytes)) {
            return Uni.createFrom().failure(new Refused("PictureInvalid", "%s does not contain such a picture".formatted(name)));
        }
        if (name.equals("messages.json") && !isObject(bytes)) {
            return Uni.createFrom().failure(new Refused("WordingInvalid", "messages.json is not a JSON object"));
        }
        return store.findOne(tenant).onItem().ifNotNull().transformToUni(t -> store.saveAsset(tenant, name, bytes));
    }

    private boolean isObject(byte[] bytes) {
        try {
            var read = json.readTree(bytes);
            return read != null && read.isObject();
        } catch (JacksonException e) {
            return false;
        }
    }

    public Uni<Boolean> removeAsset(String tenant, String name) {
        return store.removeAsset(tenant, name);
    }

    /**
     * Removes a demo tenant with its files: false when there is none. A business that is not a demo one is not removed
     * ({@link NotDemo}): its data lives on in the other services.
     */
    public Uni<Boolean> remove(String tenant) {
        return store.findOne(tenant).flatMap(t -> {
            if (t == null) return Uni.createFrom().item(false);
            if (!t.demo()) return Uni.createFrom().failure(new NotDemo("%s is not a demo business: it is not removed.".formatted(tenant)));
            return store.remove(tenant);
        });
    }

    /** A demo business does not become a real one, nor a real one a demo one. */
    public static class DemoFixed extends RuntimeException {
        DemoFixed(Tenant tenant) {
            super(tenant.demo() ? "%s is a demo business: it does not become a real one.".formatted(tenant.id())
                    : "%s is a real business: it does not become a demo one.".formatted(tenant.id()));
        }
    }

    public static class NotDemo extends RuntimeException {
        public NotDemo(String message) {
            super(message);
        }
    }
}
