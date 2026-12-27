package ch.obya.pta.booking.domain.vo;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;

/** What each session of a class (article) needs of the business's equipment. */
public record EquipmentNeeds(ArticleId article, List<Need> needs) {

    public enum Per {
        PARTICIPANT, SESSION
    }

    /** @param since when it was told: the sessions held before did not use it, as far as is known */
    public record Need(UUID equipment, int quantity, Per per, LocalDateTime since) {
        public Need {
            if (equipment == null || per == null || since == null) throw invalid("what is needed, and for whom, is required").get();
            if (quantity < 1 || quantity > EquipmentChange.MOST) throw invalid("a number up to %d is required".formatted(EquipmentChange.MOST)).get();
        }

        /** How many for so many people; none when nobody comes. */
        public int forPeople(int people) {
            if (people <= 0) return 0;
            return per == Per.SESSION ? quantity : (int) Math.min(EquipmentChange.MOST, (long) quantity * people);
        }
    }

    public EquipmentNeeds {
        ifNullThrow(article, CommonProblem.AttributeNotNull.toException("EquipmentNeeds.article"));
        needs = needs == null ? List.of() : List.copyOf(needs);
        var seen = new HashSet<UUID>();
        if (!needs.stream().allMatch(n -> seen.add(n.equipment()))) throw invalid("each only once").get();
    }

    /** These, those told before keeping since when. */
    public EquipmentNeeds after(EquipmentNeeds before) {
        return new EquipmentNeeds(article, needs.stream().map(n -> before.needs().stream().filter(b -> b.equipment().equals(n.equipment())).findFirst()
                .map(b -> new Need(n.equipment(), n.quantity(), n.per(), b.since())).orElse(n)).toList());
    }

    private static java.util.function.Supplier<ch.obya.pta.common.domain.util.Problem.Exception> invalid(String why) {
        return BookingProblem.EquipmentInvalid.toException(why);
    }
}
