package ch.obya.pta.storage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WhereTest {

    @Test
    void numbers_its_placeholders_after_the_business() {
        var where = Where.of("data->>'name' = ?", "Zumba").and(Where.of("(data->>'price')::numeric < ?", 30));
        assertThat(where.numbered(2)).isEqualTo("(data->>'name' = $2) and ((data->>'price')::numeric < $3)");
        assertThat(where.parameters()).containsExactly("Zumba", 30);
    }

    @Test
    void leaves_question_marks_in_quoted_text_alone() {
        assertThat(Where.of("data->>'q?' = ?", "x").numbered(1)).isEqualTo("data->>'q?' = $1");
    }

    @Test
    void any_of_none_is_nothing() {
        assertThat(Where.any(java.util.List.of()).sql()).isEqualTo("false");
        assertThat(Where.any(java.util.List.of(Where.of("a = ?", 1), Where.of("b = ?", 2))).numbered(1)).isEqualTo("(a = $1) or (b = $2)");
    }

    @Test
    void counts_its_parameters() {
        assertThatThrownBy(() -> Where.of("a = ? and b = ?", 1).numbered(1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void compares_only_with_known_operators() {
        assertThat(Where.compare("(data->>'price')::float8", ">=", 20.0).numbered(2)).isEqualTo("(data->>'price')::float8 >= $2");
        assertThatThrownBy(() -> Where.compare("x", "; drop", 1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Where.every(java.util.List.of()).sql()).isEqualTo("true");
    }
}
