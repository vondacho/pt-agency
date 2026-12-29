package ch.obya.pta.booking.infrastructure.web;

import org.eclipse.microprofile.openapi.models.OpenAPI;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantOpenApiFilter;
import ch.obya.pta.common.tenant.TenantRequestFilter;

/** Documents the business each call acts for, except on the platform's queries across businesses, which name none. */
public class BookingOpenApiFilter extends TenantOpenApiFilter {

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        super.filterOpenAPI(openAPI);
        openAPI.getPaths().getPathItems().forEach((path, item) -> {
            if (!path.startsWith(TenantRequestFilter.PLATFORM)) return;
            item.getOperations().values().forEach(operation -> operation.setParameters(operation.getParameters().stream()
                    .filter(p -> !TenantContext.HEADER.equals(p.getName())).toList()));
        });
    }
}
