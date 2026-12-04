package ch.obya.pta.common.tenant;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;

import org.eclipse.microprofile.rest.client.ext.ClientHeadersFactory;

import io.quarkus.arc.Arc;

/**
 * Passes the current tenant on to the service called: put {@code @RegisterClientHeaders(TenantHeadersFactory.class)}
 * on every REST client interface between services. A method may name the business itself with a
 * {@code @HeaderParam(TenantContext.HEADER)} parameter: that one is kept.
 */
@ApplicationScoped
public class TenantHeadersFactory implements ClientHeadersFactory {

    @Inject
    TenantContext context;

    @Override
    public MultivaluedMap<String, String> update(MultivaluedMap<String, String> incoming, MultivaluedMap<String, String> outgoing) {
        var headers = new MultivaluedHashMap<String, String>();
        // a call naming its business itself (a coach's agenda across businesses) keeps it
        if (outgoing.containsKey(TenantContext.HEADER)) return headers;
        if (Arc.container().requestContext().isActive()) {
            context.find().ifPresent(tenant -> headers.putSingle(TenantContext.HEADER, tenant.value()));
        }
        return headers;
    }
}
