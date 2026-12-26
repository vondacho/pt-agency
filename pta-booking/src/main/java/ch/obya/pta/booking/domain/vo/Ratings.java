package ch.obya.pta.booking.domain.vo;

import java.util.Map;

import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.common.domain.util.CommonProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;
import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * How well the business's staff find an instructor leads each class (article), from 1 to 5; a class left out is not
 * rated. For the staff only: never shown to the coach or the participants.
 */
public record Ratings(InstructorId instructor, Map<ArticleId, Integer> scores) {

    public static final int MIN = 1;
    public static final int MAX = 5;

    public Ratings {
        ifNullThrow(instructor, CommonProblem.AttributeNotNull.toException("Ratings.instructor"));
        var given = scores == null ? Map.<ArticleId, Integer>of() : scores;
        ifThrow(() -> given.values().stream().anyMatch(s -> s == null || s < MIN || s > MAX), BookingProblem.RatingInvalid.toException(MIN, MAX));
        scores = Map.copyOf(given);
    }
}
