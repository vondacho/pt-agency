package ch.obya.pta.training.infrastructure.data;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.training.domain.Exercise;
import ch.obya.pta.training.domain.Picture;
import ch.obya.pta.training.domain.Vocabulary;

/** An exercise: one document, whose id is the exercise's (a UUID, as a string). */
@MongoEntity(collection = "exercise")
public class MongoExerciseEntity extends ReactivePanacheMongoEntityBase {

    public static class PictureDocument {
        public String name;
        public String contentType;
        public long size;
    }

    @BsonId
    public String id;
    /** The business whose library it is. */
    public String tenantId;
    public Map<String, String> name;
    public Map<String, String> description;
    public Map<String, String> instructions;
    public String videoUrl;
    public String level;
    public List<String> muscles;
    public List<String> patterns;
    public List<String> equipment;
    public List<String> goals;
    public List<String> contraindications;
    public String visibility;
    public String author;
    public List<PictureDocument> pictures;
    public Instant updatedAt;

    static MongoExerciseEntity of(String tenant, Exercise e) {
        var d = new MongoExerciseEntity();
        d.id = e.id().toString();
        d.tenantId = tenant;
        d.name = e.name();
        d.description = e.description();
        d.instructions = e.instructions();
        d.videoUrl = e.videoUrl();
        d.level = e.level().name();
        d.muscles = names(e.muscles());
        d.patterns = names(e.patterns());
        d.equipment = names(e.equipment());
        d.goals = names(e.goals());
        d.contraindications = names(e.contraindications());
        d.visibility = e.visibility().name();
        d.author = e.author();
        d.pictures = e.pictures().stream().map(p -> {
            var doc = new PictureDocument();
            doc.name = p.name();
            doc.contentType = p.contentType();
            doc.size = p.size();
            return doc;
        }).toList();
        d.updatedAt = e.updatedAt();
        return d;
    }

    Exercise toDomain() {
        return new Exercise(UUID.fromString(id), name, description, instructions, videoUrl, Vocabulary.Level.valueOf(level),
                values(muscles, Vocabulary.Muscle.class), values(patterns, Vocabulary.Pattern.class),
                values(equipment, Vocabulary.Equipment.class), values(goals, Vocabulary.Goal.class),
                values(contraindications, Vocabulary.Contraindication.class), Vocabulary.Visibility.valueOf(visibility),
                author, pictures == null ? List.of() : pictures.stream().map(p -> new Picture(p.name, p.contentType, p.size)).toList(),
                updatedAt);
    }

    private static <E extends Enum<E>> List<String> names(Set<E> values) {
        return values.stream().map(Enum::name).sorted().toList();
    }

    private static <E extends Enum<E>> Set<E> values(List<String> names, Class<E> type) {
        if (names == null || names.isEmpty()) return EnumSet.noneOf(type);
        return names.stream().map(n -> Enum.valueOf(type, n)).collect(Collectors.toCollection(() -> EnumSet.noneOf(type)));
    }
}
