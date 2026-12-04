package ch.obya.pta.invoicing.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.invoicing.domain.Order;

/** The platform's figures across businesses, for its operator. */
@ApplicationScoped
public class PlatformReports {

    /**
     * What a business took online in a currency over the period, and what the platform earned on it.
     *
     * @param payments  the payments taken (refunded since included)
     * @param amount    their total, in the currency's minor unit
     * @param fees      the platform's application fees on them
     * @param refunded  the total given back since
     * @param feesBack  the fees given back with the refunds
     */
    public record BusinessFees(String business, String currency, int payments, long amount, long fees, long refunded,
                               long feesBack) {

        /** What the platform keeps. */
        public long netFees() {
            return fees - feesBack;
        }
    }

    public record Fees(LocalDate from, LocalDate to, List<BusinessFees> businesses) {
    }

    @Inject
    OrderRepository orders;

    /** The payments of {@code [from, to]} (days, in {@code zone}), per business and currency. */
    public Uni<Fees> fees(LocalDate from, LocalDate to, ZoneId zone) {
        return orders.paidBetween(from.atStartOfDay(zone).toInstant(), to.plusDays(1).atStartOfDay(zone).toInstant())
                .map(paid -> {
                    var totals = new TreeMap<String, long[]>();
                    for (var p : paid) {
                        var o = p.order();
                        var t = totals.computeIfAbsent(p.tenant() + "|" + o.currency(), k -> new long[5]);
                        t[0]++;
                        t[1] += o.amount();
                        t[2] += o.applicationFee();
                        if (o.status() == Order.Status.REFUNDED) {
                            t[3] += o.amount();
                            t[4] += o.applicationFee();
                        }
                    }
                    return new Fees(from, to, totals.entrySet().stream().map(PlatformReports::row)
                            .sorted(Comparator.comparing(BusinessFees::business).thenComparing(BusinessFees::currency)).toList());
                });
    }

    private static BusinessFees row(Map.Entry<String, long[]> e) {
        var key = e.getKey().split("\\|", 2);
        var t = e.getValue();
        return new BusinessFees(key[0], key[1], (int) t[0], t[1], t[2], t[3], t[4]);
    }
}
