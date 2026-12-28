package ch.obya.pta.tenant.infrastructure.data;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import io.quarkus.runtime.StartupEvent;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.tenant.application.TenantStore;
import ch.obya.pta.tenant.domain.Tenant;

/**
 * At start, registers the tenants of the instance folders under {@code pta.tenant.import-dir} (one folder each, see
 * {@link InstanceImporter}). A tenant already registered is left as it is, unless {@code pta.tenant.import-overwrite}
 * (development and test: the folders are the source). In development, each tenant's portals also answer at
 * {@code <slug>.localhost} ({@code pta.tenant.dev-hosts}), and the first one's at {@code localhost}.
 */
@Singleton
public class TenantBootstrap {

    private static final Logger LOG = Logger.getLogger(TenantBootstrap.class);

    @Inject
    TenantStore store;

    /** Folders of instance folders, comma separated; those that do not exist are passed over. */
    @ConfigProperty(name = "pta.tenant.import-dir")
    Optional<List<String>> importDirs;

    @ConfigProperty(name = "pta.tenant.import-overwrite", defaultValue = "false")
    boolean overwrite;

    @ConfigProperty(name = "pta.tenant.dev-hosts", defaultValue = "false")
    boolean devHosts;

    void onStart(@Observes StartupEvent event) throws java.io.IOException {
        var folders = new ArrayList<Path>();
        for (var dir : importDirs.orElse(List.of())) if (!dir.isBlank()) folders.addAll(InstanceImporter.folders(Path.of(dir.strip())));
        var instances = new ArrayList<InstanceImporter.Instance>();
        for (int i = 0; i < folders.size(); i++) {
            var first = i == 0;
            instances.add(InstanceImporter.read(folders.get(i), id -> devHosts ? devHosts(id, first) : List.of()));
        }
        Multi.createFrom().iterable(instances)
                .onItem().transformToUniAndConcatenate(this::register)
                .collect().asList()
                .await().indefinitely();
    }

    private Uni<Void> register(InstanceImporter.Instance instance) {
        var tenant = instance.tenant();
        return store.findOne(tenant.id()).flatMap(existing -> {
            if (existing != null && !overwrite) {
                LOG.debugf("tenant %s already registered: left as it is", tenant.id());
                return Uni.createFrom().voidItem();
            }
            LOG.infof("tenant %s registered from its instance folder (%d brand files)", tenant.id(), instance.assets().size());
            return store.save(tenant)
                    .flatMap(created -> Multi.createFrom().iterable(instance.assets().entrySet())
                            .onItem().transformToUniAndConcatenate(a -> store.saveAsset(tenant.id(), a.getKey(), a.getValue()))
                            .collect().asList())
                    .replaceWithVoid();
        });
    }

    private static List<Tenant.Host> devHosts(String id, boolean first) {
        var hosts = new ArrayList<Tenant.Host>();
        for (var portal : Tenant.Portal.values()) {
            hosts.add(new Tenant.Host(id + ".localhost", portal));
            if (first) hosts.add(new Tenant.Host("localhost", portal));
        }
        return hosts;
    }
}
