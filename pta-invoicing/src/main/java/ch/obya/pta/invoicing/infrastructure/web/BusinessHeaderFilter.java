package ch.obya.pta.invoicing.infrastructure.web;

import ch.obya.pta.common.tenant.TenantContext;
import ch.obya.pta.common.tenant.TenantOpenApiFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;

/** Documents the header naming the business on every operation but the webhooks and the platform's own, which take none. */
public class BusinessHeaderFilter extends TenantOpenApiFilter {

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        super.filterOpenAPI(openAPI);
        if (openAPI.getPaths() == null || openAPI.getPaths().getPathItems() == null) return;
        openAPI.getPaths().getPathItems().forEach((path, item) -> {
            if (!path.startsWith("/platform/")) return;
            item.getOperations().values().forEach(operation -> {
                if (operation.getParameters() == null) return;
                operation.setParameters(operation.getParameters().stream()
                        .filter(parameter -> !TenantContext.HEADER.equals(parameter.getName())).toList());
            });
        });
    }
}
