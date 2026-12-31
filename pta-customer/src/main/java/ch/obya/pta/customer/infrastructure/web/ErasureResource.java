package ch.obya.pta.customer.infrastructure.web;

import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.ErasureService;
import ch.obya.pta.customer.domain.vo.CustomerId;

/** Who a former client was, erased before the time when they ask for it. The back office's only. */
@Path("/customers/{id}/erasure")
public class ErasureResource {

    @Inject
    ErasureService service;

    /** For good, at once here, now or by the next days in the other services. What they bought stays, as nobody's. Erased already: nothing changes. */
    @POST
    @ResponseStatus(204)
    @APIResponse(responseCode = "204", description = "Erased")
    @APIResponse(responseCode = "404", description = "No such client",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    @APIResponse(responseCode = "409", description = "The account is open, or still being closed",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(type = SchemaType.OBJECT)))
    public Uni<Void> erase(@RestPath CustomerId id) {
        return service.forgetNow(id);
    }
}
