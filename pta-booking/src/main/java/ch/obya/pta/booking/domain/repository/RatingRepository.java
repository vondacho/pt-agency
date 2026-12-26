package ch.obya.pta.booking.domain.repository;

import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.vo.InstructorId;
import ch.obya.pta.booking.domain.vo.Ratings;

/** The current ratings of the business's instructors, by its staff. */
public interface RatingRepository {

    /** Those rated once at least. */
    Uni<List<Ratings>> findAll();

    /** Replaces the instructor's ratings. */
    Uni<Void> save(Ratings ratings);

    Uni<Void> remove(InstructorId instructor);
}
