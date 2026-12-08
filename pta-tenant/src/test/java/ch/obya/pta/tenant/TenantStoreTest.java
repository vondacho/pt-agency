package ch.obya.pta.tenant;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import io.quarkus.test.vertx.UniAsserter;

import ch.obya.pta.tenant.application.TenantStore;
import ch.obya.pta.tenant.domain.Tenant;

import static org.assertj.core.api.Assertions.assertThat;

/** The storage built (PostgreSQL; MongoDB with the Maven profile mongodb): the same behaviour. */
@QuarkusTest
class TenantStoreTest {

    static final String FRANCOIS = "francois-marques";

    @Inject
    TenantStore store;

    private static Tenant copy(Tenant t, String id, java.util.List<Tenant.Host> hosts) {
        return new Tenant(id, t.name(), t.status(), t.currency(), hosts, t.offerings(), t.brand());
    }

    @RunOnVertxContext
    @Test
    void saving_again_replaces_and_is_no_creation(UniAsserter asserter) {
        asserter.assertThat(() -> store.findOne(FRANCOIS).flatMap(store::save), created -> assertThat(created).isFalse());
        asserter.assertThat(() -> store.findOne(FRANCOIS), t -> assertThat(t.id()).isEqualTo(FRANCOIS));
    }

    @RunOnVertxContext
    @Test
    void a_host_serves_one_business_s_portal(UniAsserter asserter) {
        var id = "copy-" + System.nanoTime();
        asserter.assertFailedWith(() -> store.findOne(FRANCOIS).flatMap(t -> store.save(copy(t, id, t.hosts()))),
                f -> assertThat(f).isInstanceOf(TenantStore.HostTaken.class));
        // nothing of the refused business is kept
        asserter.assertThat(() -> store.findOne(id), t -> assertThat(t).isNull());
        asserter.assertThat(() -> store.findOne(FRANCOIS).flatMap(t -> store.save(copy(t, id, java.util.List.of()))),
                created -> assertThat(created).isTrue());
        asserter.assertThat(() -> store.findOne(FRANCOIS).flatMap(t -> store.findByHost(t.hosts().get(0).host(), t.hosts().get(0).portal())),
                t -> assertThat(t.id()).isEqualTo(FRANCOIS));
    }

    @RunOnVertxContext
    @Test
    void a_file_is_kept_with_its_bytes_until_removed(UniAsserter asserter) {
        var bytes = "body { color: red }".getBytes();
        asserter.assertThat(() -> store.saveAsset(FRANCOIS, "test.css", bytes), a -> assertThat(a.size()).isEqualTo(bytes.length));
        asserter.assertThat(() -> store.asset(FRANCOIS, "test.css"), c -> assertThat(c.bytes()).isEqualTo(bytes));
        asserter.assertThat(() -> store.assetsOf(FRANCOIS), l -> assertThat(l).extracting(a -> a.name()).contains("test.css", "logo.svg"));
        asserter.assertThat(() -> store.removeAsset(FRANCOIS, "test.css"), removed -> assertThat(removed).isTrue());
        asserter.assertThat(() -> store.asset(FRANCOIS, "test.css"), c -> assertThat(c).isNull());
    }
}
