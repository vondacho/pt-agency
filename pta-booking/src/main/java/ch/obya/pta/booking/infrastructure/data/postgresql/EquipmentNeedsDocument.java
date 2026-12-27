package ch.obya.pta.booking.infrastructure.data.postgresql;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import ch.obya.pta.booking.domain.vo.ArticleId;
import ch.obya.pta.booking.domain.vo.EquipmentNeeds;

/** What a class needs of the equipment, as stored (in PostgreSQL and in MongoDB) under the article's id. */
public class EquipmentNeedsDocument {

    public List<NeedDocument> needs = new ArrayList<>();

    public static class NeedDocument {
        public String equipment;
        public int quantity;
        public EquipmentNeeds.Per per;
        public LocalDateTime since;
    }

    public static EquipmentNeedsDocument of(EquipmentNeeds needs) {
        var d = new EquipmentNeedsDocument();
        needs.needs().forEach(n -> {
            var need = new NeedDocument();
            need.equipment = n.equipment().toString();
            need.quantity = n.quantity();
            need.per = n.per();
            need.since = n.since();
            d.needs.add(need);
        });
        return d;
    }

    public EquipmentNeeds toDomain(String article) {
        return new EquipmentNeeds(new ArticleId(UUID.fromString(article)), needs.stream()
                .map(n -> new EquipmentNeeds.Need(UUID.fromString(n.equipment), n.quantity, n.per, n.since)).toList());
    }
}
