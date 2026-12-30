package ch.obya.pta.customer.infrastructure.external;

import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.customer.application.BusinessDirectory;
import ch.obya.pta.customer.domain.util.CustomerProblem;

/** The current business as pta-tenant registers it. */
@ApplicationScoped
public class BusinessDirectoryAdapter implements BusinessDirectory {

    @RestClient
    TenantClient client;

    @Inject
    TenantContext tenant;

    @Override
    public Uni<Business> current() {
        return client.tenant(tenant.current().value())
                .map(TenantView::toBusiness)
                .onFailure().transform(f -> CustomerProblem.ServiceUnavailable.toException("pta-tenant", f.getMessage()).get());
    }

    /** The part of pta-tenant's business needed here. */
    public record TenantView(String name, List<HostView> hosts, BrandView brand, boolean demo) {
        public record HostView(String host, String portal) {
        }

        public record BrandView(String defaultLanguage, List<String> languages, ContactView contact) {
        }

        public record ContactView(String email) {
        }

        Business toBusiness() {
            var languages = brand == null || brand.languages() == null ? List.of("en") : brand.languages();
            var first = brand == null || brand.defaultLanguage() == null ? languages.getFirst() : brand.defaultLanguage();
            var email = brand == null || brand.contact() == null ? null : brand.contact().email();
            return new Business(name, hostOf("WWW"), languages, first, email, demo, hostOf("WORKSPACE"), hostOf("BACKOFFICE"));
        }

        private String hostOf(String portal) {
            return hosts == null ? null : hosts.stream().filter(h -> portal.equals(h.portal())).map(HostView::host).findFirst().orElse(null);
        }
    }

    @Path("/tenants")
    @RegisterRestClient(configKey = "tenant")
    @RegisterProvider(CallerSignature.class)
    public interface TenantClient {
        @GET
        @Path("/{id}")
        Uni<TenantView> tenant(@RestPath String id);
    }
}
