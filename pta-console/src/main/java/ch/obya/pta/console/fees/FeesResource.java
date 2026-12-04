package ch.obya.pta.console.fees;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.console.Problems;
import ch.obya.pta.console.businesses.TenantClient;

/** What the businesses took online over a period, and the platform's fees on it. */
@Path("/fees")
@Produces(MediaType.APPLICATION_JSON)
public class FeesResource {

    /** A business's line, with its name; amounts in the currency's minor unit. */
    public record Line(String business, String name, String currency, int payments, long amount, long fees, long refunded,
                       long feesBack, long netFees) {
    }

    public record Fees(LocalDate from, LocalDate to, List<Line> businesses) {
    }

    @Inject
    @RestClient
    InvoicingClient invoicing;

    @Inject
    @RestClient
    TenantClient tenants;

    /** From {@code from} to {@code to} (included; default: this month so far). */
    @GET
    public Uni<Fees> fees(@RestQuery LocalDate from, @RestQuery LocalDate to) {
        return invoicing.fees(from, to)
                .onFailure().transform(f -> Problems.relay(f, "The payments are temporarily unavailable."))
                .flatMap(fees -> tenants.all()
                        .map(list -> list.stream().collect(Collectors.toMap(t -> t.path("id").asText(), t -> t.path("name").asText(), (a, b) -> a)))
                        .onFailure().recoverWithItem(Map.of())
                        .map(names -> new Fees(fees.from(), fees.to(), fees.businesses().stream()
                                .map(b -> new Line(b.business(), names.getOrDefault(b.business(), b.business()), b.currency(),
                                        b.payments(), b.amount(), b.fees(), b.refunded(), b.feesBack(), b.fees() - b.feesBack()))
                                .toList())));
    }
}
