package ch.obya.pta.training.infrastructure.web;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import ch.obya.pta.training.domain.Vocabulary;

/** The words exercises are described with, the same for every business (no {@code X-PTA-Tenant}): for the portals to offer and name in each language. */
@Path("/platform/vocabulary")
@Produces(MediaType.APPLICATION_JSON)
public class VocabularyResource {

    @GET
    public Map<String, List<String>> vocabulary() {
        return Map.of(
                "levels", names(Vocabulary.Level.values()),
                "muscles", names(Vocabulary.Muscle.values()),
                "patterns", names(Vocabulary.Pattern.values()),
                "equipment", names(Vocabulary.Equipment.values()),
                "goals", names(Vocabulary.Goal.values()),
                "contraindications", names(Vocabulary.Contraindication.values()),
                "visibilities", names(Vocabulary.Visibility.values()),
                "questions", names(ch.obya.pta.training.domain.Anamnesis.Question.values()),
                "languages", Vocabulary.LANGUAGES);
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }
}
