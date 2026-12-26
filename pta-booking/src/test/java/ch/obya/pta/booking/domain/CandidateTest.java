package ch.obya.pta.booking.domain;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import ch.obya.pta.booking.domain.vo.Candidate;
import ch.obya.pta.booking.domain.vo.Instructor;
import ch.obya.pta.booking.domain.vo.InstructorId;

import static org.assertj.core.api.Assertions.assertThat;

/** The priority policy: the rating and the week's sessions both count. */
class CandidateTest {

    private static Candidate candidate(String name, Integer rating, int sessions) {
        return new Candidate(new Instructor(new InstructorId(java.util.UUID.randomUUID()), name, null), rating, sessions);
    }

    private static java.util.List<String> order(Candidate... candidates) {
        return Stream.of(candidates).sorted(Candidate.PRIORITY).map(c -> c.instructor().name()).toList();
    }

    @Test
    void the_better_rated_comes_first_until_they_lead_too_many_sessions() {
        assertThat(order(candidate("four", 4, 0), candidate("five", 5, 0))).containsExactly("five", "four");
        assertThat(order(candidate("four", 4, 0), candidate("five", 5, 1))).containsExactly("five", "four");
        assertThat(order(candidate("five", 5, 3), candidate("four", 4, 0))).containsExactly("four", "five");
    }

    @Test
    void as_good_the_one_with_fewer_sessions_then_by_name() {
        assertThat(order(candidate("five", 5, 2), candidate("four", 4, 0))).containsExactly("four", "five");
        assertThat(order(candidate("Zoé", 4, 1), candidate("Ada", 4, 1))).containsExactly("Ada", "Zoé");
    }

    @Test
    void not_rated_is_the_middle_of_the_scale() {
        assertThat(order(candidate("two", 2, 0), candidate("unrated", null, 0), candidate("four", 4, 0)))
                .containsExactly("four", "unrated", "two");
    }
}
