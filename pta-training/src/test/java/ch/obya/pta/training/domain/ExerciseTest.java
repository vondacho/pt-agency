package ch.obya.pta.training.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ExerciseTest {

    private static Exercise withVideo(String url) {
        return new Exercise(UUID.randomUUID(), Map.of("en", "Squat"), null, null, url, null, null, null, null, null,
                null, null, "lea", List.of(), Instant.now());
    }

    @Test
    void defaults_a_beginner_private_body_weight_exercise() {
        var e = withVideo(null);
        assertThat(e.level()).isEqualTo(Vocabulary.Level.BEGINNER);
        assertThat(e.visibility()).isEqualTo(Vocabulary.Visibility.PRIVATE);
        assertThat(e.equipment()).containsExactly(Vocabulary.Equipment.NONE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://www.youtube.com/watch?v=MeIiIdhvXT4", "https://youtu.be/MeIiIdhvXT4?t=12",
            "https://www.youtube.com/shorts/MeIiIdhvXT4", "https://vimeo.com/76979871", "https://player.vimeo.com/video/76979871"})
    void links_youtube_and_vimeo_videos(String url) {
        assertThat(withVideo(url).videoUrl()).isEqualTo(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://www.youtube.com/watch?v=MeIiIdhvXT4", "https://evil.example/watch?v=MeIiIdhvXT4",
            "javascript:alert(1)", "https://youtube.com.evil.example/watch?v=MeIiIdhvXT4"})
    void refuses_other_links(String url) {
        assertThatThrownBy(() -> withVideo(url)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void has_a_name_in_a_language_of_the_platform() {
        assertThatThrownBy(() -> new Exercise(UUID.randomUUID(), Map.of("en", " "), null, null, null, null, null, null,
                null, null, null, null, "lea", List.of(), Instant.now())).hasMessageContaining("has a name");
        assertThatThrownBy(() -> new Exercise(UUID.randomUUID(), Map.of("it", "Squat"), null, null, null, null, null, null,
                null, null, null, null, "lea", List.of(), Instant.now())).hasMessageContaining("not [it]");
    }

    @Test
    void names_itself_in_a_language_else_in_its_first() {
        var e = new Exercise(UUID.randomUUID(), Map.of("fr", "Pompe"), null, null, null, null, Set.of(), Set.of(),
                Set.of(), Set.of(), Set.of(), null, "lea", List.of(), Instant.now());
        assertThat(e.nameIn("en")).isEqualTo("Pompe");
    }

    @Test
    void keeps_pictures_of_their_claimed_kind_only() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0};
        assertThat(Picture.of("a.png", "image/png", png).size()).isEqualTo(10);
        assertThatThrownBy(() -> Picture.of("a.jpg", "image/jpeg", png)).hasMessageContaining("not the image/jpeg");
        assertThatThrownBy(() -> Picture.of("a.gif", "image/gif", png)).hasMessageContaining("JPEG, PNG or WebP");
        assertThatThrownBy(() -> Picture.of("a.png", "image/png", new byte[(int) Picture.MAX_SIZE + 1])).hasMessageContaining("5 MB");
    }
}
