package ch.obya.pta.common.tenant;

import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.parameters.Parameter;

/**
 * Documents the {@value TenantContext#HEADER} header on every operation but the webhooks. A service enables it with
 * {@code mp.openapi.filter=ch.obya.pta.common.tenant.TenantOpenApiFilter}.
 */
public class TenantOpenApiFilter implements OASFilter {

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        if (openAPI.getPaths() == null || openAPI.getPaths().getPathItems() == null) return;
        openAPI.getPaths().getPathItems().forEach((path, item) -> {
            if (path.startsWith("/webhooks/")) return;
            item.getOperations().values().forEach(operation -> operation.addParameter(OASFactory.createParameter()
                    .name(TenantContext.HEADER)
                    .in(Parameter.In.HEADER)
                    .required(true)
                    .description("The business the call acts for: its slug, e.g. francois-marques")
                    .schema(OASFactory.createSchema()
                            .addType(org.eclipse.microprofile.openapi.models.media.Schema.SchemaType.STRING)
                            .pattern("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$"))));
        });
    }
}
