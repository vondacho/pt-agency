package ch.obya.pta.training.infrastructure.data.postgresql;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ch.obya.pta.training.domain.Purchase;

/** A pack a customer bought; id {@code <business>/<customer>/<pack>}. */
public class PurchaseDocument {
    public String id;
    public String customer;
    public String pack;
    public Map<String, String> title;
    public Map<String, String> description;
    public List<String> exercises;
    public String order;
    public Instant at;

    public static PurchaseDocument of(String business, Purchase p) {
        var d = new PurchaseDocument();
        d.id = business + "/" + p.customer() + "/" + p.pack();
        d.customer = p.customer().toString();
        d.pack = p.pack().toString();
        d.title = p.title();
        d.description = p.description();
        d.exercises = p.exercises().stream().map(UUID::toString).toList();
        d.order = p.order().toString();
        d.at = p.at();
        return d;
    }

    public Purchase toDomain() {
        return new Purchase(UUID.fromString(customer), UUID.fromString(pack), title, description,
                exercises == null ? null : exercises.stream().map(UUID::fromString).toList(), UUID.fromString(order), at);
    }
}
