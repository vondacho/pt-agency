package ch.obya.pta.training.domain;

import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import ch.obya.pta.training.domain.Vocabulary.Contraindication;
import ch.obya.pta.training.domain.Vocabulary.Equipment;
import ch.obya.pta.training.domain.Vocabulary.Goal;
import ch.obya.pta.training.domain.Vocabulary.Level;
import ch.obya.pta.training.domain.Vocabulary.Muscle;
import ch.obya.pta.training.domain.Vocabulary.Visibility;

/**
 * An exercise of a business's library: its name, description and instructions in the languages it is written in, its
 * demonstration (pictures stored with it, a video linked: YouTube or Vimeo), what it trains and needs, its level, the
 * conditions it may not suit, and who may use it.
 *
 * @param instructions the steps, one per line, per language
 * @param author       the coach who wrote it (their account)
 */
public record Exercise(UUID id, Map<String, String> name, Map<String, String> description,
                       Map<String, String> instructions, String videoUrl, Level level, Set<Muscle> muscles,
                       Set<Vocabulary.Pattern> patterns, Set<Equipment> equipment, Set<Goal> goals,
                       Set<Contraindication> contraindications, Visibility visibility, String author,
                       List<Picture> pictures, Instant updatedAt) {

    /** A YouTube (watch, short, youtu.be) or Vimeo link. */
    static final Pattern VIDEO = Pattern.compile(
            "^https://(?:(?:www\\.|m\\.)?youtube\\.com/(?:watch\\?v=|shorts/)[\\w-]{11}|youtu\\.be/[\\w-]{11}"
                    + "|(?:www\\.)?vimeo\\.com/\\d+(?:/[\\w]+)?|player\\.vimeo\\.com/video/\\d+)(?:[?&#][^\\s]*)?$");

    public Exercise {
        if (id == null) throw new IllegalArgumentException("An exercise has an id.");
        name = texts(name, "name", 120);
        if (name.isEmpty()) throw new IllegalArgumentException("An exercise has a name, in one language at least.");
        description = texts(description, "description", 2000);
        instructions = texts(instructions, "instructions", 4000);
        if (videoUrl != null && videoUrl.isBlank()) videoUrl = null;
        if (videoUrl != null && !VIDEO.matcher(videoUrl.strip()).matches()) {
            throw new IllegalArgumentException("The video is a YouTube or Vimeo link (https).");
        }
        videoUrl = videoUrl == null ? null : videoUrl.strip();
        level = level == null ? Level.BEGINNER : level;
        muscles = copy(muscles, Muscle.class);
        patterns = copy(patterns, Vocabulary.Pattern.class);
        equipment = equipment == null || equipment.isEmpty() ? EnumSet.of(Equipment.NONE) : EnumSet.copyOf(equipment);
        goals = copy(goals, Goal.class);
        contraindications = copy(contraindications, Contraindication.class);
        visibility = visibility == null ? Visibility.PRIVATE : visibility;
        pictures = pictures == null ? List.of() : List.copyOf(pictures);
        if (pictures.size() > Picture.MAX_COUNT) throw new IllegalArgumentException("At most 6 pictures per exercise.");
    }

    /** The same exercise with these pictures. */
    public Exercise withPictures(List<Picture> pictures) {
        return new Exercise(id, name, description, instructions, videoUrl, level, muscles, patterns, equipment, goals,
                contraindications, visibility, author, pictures, Instant.now());
    }

    /** Its name in the language, else in the first it has. */
    public String nameIn(String language) {
        return name.getOrDefault(language, name.values().iterator().next());
    }

    private static Map<String, String> texts(Map<String, String> texts, String what, int max) {
        var kept = new LinkedHashMap<String, String>();
        if (texts == null) return kept;
        for (var language : Vocabulary.LANGUAGES) {
            var text = texts.get(language);
            if (text == null || text.isBlank()) continue;
            if (text.length() > max) throw new IllegalArgumentException("The %s (%s) is at most %d characters.".formatted(what, language, max));
            kept.put(language, text.strip());
        }
        var unknown = texts.keySet().stream().filter(l -> !Vocabulary.LANGUAGES.contains(l)).toList();
        if (!unknown.isEmpty()) throw new IllegalArgumentException("Exercises are written in %s, not %s.".formatted(Vocabulary.LANGUAGES, unknown));
        return kept;
    }

    private static <E extends Enum<E>> Set<E> copy(Set<E> values, Class<E> type) {
        return values == null || values.isEmpty() ? EnumSet.noneOf(type) : EnumSet.copyOf(values);
    }
}
