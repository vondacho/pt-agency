package ch.obya.pta.www.auth;

import ch.obya.pta.common.tenant.edge.BusinessSignIn;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import io.quarkus.oidc.OidcTenantConfig;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.core.net.HostAndPort;
import io.vertx.ext.web.RoutingContext;

import ch.obya.pta.common.tenant.edge.EdgeTenantResolver;
import ch.obya.pta.common.tenant.edge.TenantRegistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/** The sign-in of the business of the host: its own OIDC tenant, asking for its organization. */
@QuarkusTest
@TestProfile(BusinessSignInTest.ByHost.class)
class BusinessSignInTest {

    public static class ByHost implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("pta.tenant", "");
        }
    }

    @InjectMock
    @RestClient
    TenantRegistry registry;

    @Inject
    EdgeTenantResolver resolver;

    @Inject
    BusinessSignIn signIn;

    @BeforeEach
    void registry() {
        resolver.forget();
        var luisa = new TenantRegistry.Tenant("luisa-castaneda", "Luisa Castañeda", "ACTIVE", "CHF", Set.of(), null);
        when(registry.byHost(anyString(), eq("WWW"))).thenReturn(Uni.createFrom().failure(new NotFoundException()));
        when(registry.byHost("luisa-castaneda.localhost", "WWW")).thenReturn(Uni.createFrom().item(luisa));
        when(registry.assets("luisa-castaneda")).thenReturn(Uni.createFrom().item(List.of()));
    }

    private OidcTenantConfig resolve(String host) {
        var request = Mockito.mock(HttpServerRequest.class);
        when(request.authority()).thenReturn(HostAndPort.create(host, 8081));
        var context = Mockito.mock(RoutingContext.class);
        when(context.request()).thenReturn(request);
        return signIn.resolve(context, null).await().atMost(Duration.ofSeconds(5));
    }

    @Test
    void the_business_of_the_host_signs_in_with_its_organization() {
        var tenant = resolve("luisa-castaneda.localhost");
        assertThat(tenant.tenantId()).contains("business-luisa-castaneda");
        assertThat(tenant.authentication().scopes().orElseThrow()).contains("organization:luisa-castaneda");
        // the same tenant each time
        assertThat(resolve("luisa-castaneda.localhost")).isSameAs(tenant);
    }

    @Test
    void a_host_of_no_business_keeps_the_default_sign_in() {
        assertThat(resolve("nobody.example")).isNull();
    }
}
