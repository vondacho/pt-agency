package ch.obya.pta.booking.domain.vo;

import java.util.UUID;

import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.vo.Identity;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;

/** What the sessions scheduled together, one per date, have in common. */
public record SeriesId(UUID id) implements Identity {
    public SeriesId {
        ifNullThrow(id, CommonProblem.AttributeNotNull.toException("SeriesId.id"));
    }

    public static SeriesId create() {
        return new SeriesId(UUID.randomUUID());
    }
}
