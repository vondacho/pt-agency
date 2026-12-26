package ch.obya.pta.shopping.domain.vo;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

import ch.obya.pta.shopping.domain.util.ArticleProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * An article's name and description in another language than its own, as written; null: not translated, the article's
 * own is shown.
 */
public record Translation(String name, String description) {

    public Translation {
        name = name == null || name.isBlank() ? null : name.strip();
        description = description == null || description.isBlank() ? null : description.strip();
    }

    /** By language (two letters, e.g. {@code fr}), without those that translate nothing. */
    public static Map<String, Translation> byLanguage(Map<String, Translation> translations) {
        var kept = new TreeMap<String, Translation>();
        if (translations != null) {
            translations.forEach((language, translation) -> {
                ifThrow(() -> language == null || !language.matches("[a-z]{2}"), ArticleProblem.LanguageInvalid.toException(language));
                if (translation != null && (translation.name != null || translation.description != null)) kept.put(language, translation);
            });
        }
        return Collections.unmodifiableMap(kept);
    }
}
