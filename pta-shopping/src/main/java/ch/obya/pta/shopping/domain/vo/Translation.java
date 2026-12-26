package ch.obya.pta.shopping.domain.vo;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import ch.obya.pta.shopping.domain.util.ArticleProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * An article's words in another language than its own, as written; null (no objective): not translated, the article's
 * own is shown.
 *
 * @param objectives a course's objectives, in order: shown in place of all of its own; its level, prerequisites and what
 *                   to bring are a course's too
 */
public record Translation(String name, String description, List<String> objectives, String level, String prerequisites,
                          String whatToBring) {

    public Translation {
        name = words(name);
        description = words(description);
        objectives = objectives == null ? List.of() : objectives.stream().map(Translation::words).filter(Objects::nonNull).toList();
        level = words(level);
        prerequisites = words(prerequisites);
        whatToBring = words(whatToBring);
    }

    public Translation(String name, String description) {
        this(name, description, null, null, null, null);
    }

    private static String words(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private boolean translatesNothing() {
        return name == null && description == null && objectives.isEmpty()
                && level == null && prerequisites == null && whatToBring == null;
    }

    /** By language (two letters, e.g. {@code fr}), without those that translate nothing. */
    public static Map<String, Translation> byLanguage(Map<String, Translation> translations) {
        var kept = new TreeMap<String, Translation>();
        if (translations != null) {
            translations.forEach((language, translation) -> {
                ifThrow(() -> language == null || !language.matches("[a-z]{2}"), ArticleProblem.LanguageInvalid.toException(language));
                if (translation != null && !translation.translatesNothing()) kept.put(language, translation);
            });
        }
        return Collections.unmodifiableMap(kept);
    }
}
