package ch.obya.pta.www.tenant;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;

import org.eclipse.microprofile.rest.client.ext.ClientHeadersFactory;

import io.quarkus.arc.Arc;

/** Names the request's business to the services (X-PTA-Tenant), on every call made while serving it. */
@ApplicationScoped
public class TenantHeaders implements ClientHeadersFactory {

    public static final String HEADER = "X-PTA-Tenant";

    @Inject
    CurrentTenant current;

    @Override
    public MultivaluedMap<String, String> update(MultivaluedMap<String, String> incoming, MultivaluedMap<String, String> outgoing) {
        var headers = new MultivaluedHashMap<String, String>();
        if (Arc.container().requestContext().isActive()) current.id().ifPresent(id -> headers.putSingle(HEADER, id));
        return headers;
    }
}
