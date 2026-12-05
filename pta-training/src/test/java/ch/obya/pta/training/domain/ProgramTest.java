package ch.obya.pta.training.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ProgramTest {

    private static final UUID SQUAT = UUID.randomUUID();

    private static Program of(UUID customer, Program.Status status, List<Program.Session> sessions) {
        return new Program(UUID.randomUUID(), customer, "Strong back", null, 6, null, status, sessions, "lea", Instant.now());
    }

    @Test
    void a_block_is_reps_or_seconds() {
        assertThat(new Program.Block(SQUAT, 3, 10, null, "12 kg", null, 90, null).reps()).isEqualTo(10);
        assertThat(new Program.Block(SQUAT, 3, null, 30, null, null, null, null).seconds()).isEqualTo(30);
        assertThatThrownBy(() -> new Program.Block(SQUAT, 3, 10, 30, null, null, null, null)).hasMessageContaining("one of them");
        assertThatThrownBy(() -> new Program.Block(SQUAT, 3, null, null, null, null, null, null)).hasMessageContaining("one of them");
        assertThatThrownBy(() -> new Program.Block(SQUAT, 0, 10, null, null, null, null, null)).hasMessageContaining("sets");
        assertThatThrownBy(() -> new Program.Block(SQUAT, 3, 10, null, null, null, 2000, null)).hasMessageContaining("rest");
    }

    @Test
    void a_template_is_never_assigned_and_an_assigned_one_has_exercises() {
        var session = new Program.Session("A", null, List.of(new Program.Block(SQUAT, 3, 10, null, null, null, null, null)));
        assertThat(of(null, null, List.of(session)).template()).isTrue();
        assertThatThrownBy(() -> of(null, Program.Status.ASSIGNED, List.of(session))).hasMessageContaining("template");
        assertThatThrownBy(() -> of(UUID.randomUUID(), Program.Status.ASSIGNED, List.of(new Program.Session("A", null, List.of()))))
                .hasMessageContaining("has exercises");
        assertThat(of(UUID.randomUUID(), Program.Status.ASSIGNED, List.of(session, session)).exercises()).containsExactly(SQUAT);
    }

    @Test
    void has_a_title_and_a_reasonable_length() {
        assertThatThrownBy(() -> new Program(UUID.randomUUID(), null, " ", null, 4, null, null, null, "lea", Instant.now())).hasMessageContaining("title");
        assertThatThrownBy(() -> new Program(UUID.randomUUID(), null, "X", null, 60, null, null, null, "lea", Instant.now())).hasMessageContaining("weeks");
    }
}
