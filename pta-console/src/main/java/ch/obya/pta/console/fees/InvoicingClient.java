package ch.obya.pta.console.fees;

import java.time.LocalDate;
import java.util.List;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

/** pta-invoicing's figures across businesses (no business named: {@code /platform/}). */
@RegisterRestClient(configKey = "invoicing")
@Path("/platform")
public interface InvoicingClient {

    /** In the currency's minor unit. */
    record BusinessFees(String business, String currency, int payments, long amount, long fees, long refunded,
                        long feesBack) {
    }

    record Fees(LocalDate from, LocalDate to, List<BusinessFees> businesses) {
    }

    @GET
    @Path("/fees")
    Uni<Fees> fees(@RestQuery LocalDate from, @RestQuery LocalDate to);
}
