package ch.obya.pta.invoicing.infrastructure.web;

import java.time.LocalDate;
import java.time.ZoneId;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.resteasy.reactive.RestQuery;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.application.PlatformReports;

/**
 * The platform's figures across businesses, for its operator (pta-console): no {@code X-PTA-Tenant}, like every path
 * under {@code /platform/}.
 */
@Path("/platform")
@Produces(MediaType.APPLICATION_JSON)
public class PlatformResource {

    @Inject
    PlatformReports reports;

    /** The platform's time zone: a day of a report starts at its midnight. */
    @ConfigProperty(name = "pta.platform.zone", defaultValue = "Europe/Zurich")
    ZoneId zone;

    /**
     * The payments taken from {@code from} to {@code to} (days, included; default: this month so far), per business
     * and currency, with the platform's fees and what was refunded.
     */
    @GET
    @Path("/fees")
    public Uni<PlatformReports.Fees> fees(@RestQuery LocalDate from, @RestQuery LocalDate to) {
        var today = LocalDate.now(zone);
        var start = from == null ? today.withDayOfMonth(1) : from;
        var end = to == null ? today : to;
        if (end.isBefore(start)) throw new BadRequestException("'to' must not be before 'from'");
        return reports.fees(start, end, zone);
    }
}
