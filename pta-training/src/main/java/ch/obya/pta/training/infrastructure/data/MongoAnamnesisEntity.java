package ch.obya.pta.training.infrastructure.data;

import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bson.codecs.pojo.annotations.BsonId;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.training.domain.Anamnesis;
import ch.obya.pta.training.domain.Vocabulary;

/** One version of a customer's anamnesis: {@code <business>/<customer>/<version>}. Health data: see the ADR 0006. */
@MongoEntity(collection = "anamnesis")
public class MongoAnamnesisEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    public String tenantId;
    public String customer;
    public int version;
    public List<String> goals;
    public String level;
    public Integer sessionsPerWeek;
    public Integer minutesPerSession;
    public List<String> equipment;
    public List<String> conditions;
    public String injuries;
    public Map<String, Boolean> screening;
    public String medications;
    public String notes;
    public Instant consentAt;
    public String consentText;
    public Instant submittedAt;
    public String reviewedBy;
    public Instant reviewedAt;
    public String reviewNotes;
    /** Whether this is the customer's latest version (the one to read, or to review). */
    public boolean latest;

    static MongoAnamnesisEntity of(String tenant, Anamnesis a) {
        var d = new MongoAnamnesisEntity();
        d.id = tenant + "/" + a.customer() + "/" + a.version();
        d.tenantId = tenant;
        d.customer = a.customer().toString();
        d.version = a.version();
        d.goals = names(a.goals());
        d.level = a.level().name();
        d.sessionsPerWeek = a.sessionsPerWeek();
        d.minutesPerSession = a.minutesPerSession();
        d.equipment = names(a.equipment());
        d.conditions = names(a.conditions());
        d.injuries = a.injuries();
        d.screening = new LinkedHashMap<>();
        a.screening().forEach((q, v) -> d.screening.put(q.name(), v));
        d.medications = a.medications();
        d.notes = a.notes();
        d.consentAt = a.consent().at();
        d.consentText = a.consent().text();
        d.submittedAt = a.submittedAt();
        if (a.review() != null) {
            d.reviewedBy = a.review().coach();
            d.reviewedAt = a.review().at();
            d.reviewNotes = a.review().notes();
        }
        d.latest = true;
        return d;
    }

    Anamnesis toDomain() {
        var answers = new LinkedHashMap<Anamnesis.Question, Boolean>();
        if (screening != null) screening.forEach((q, v) -> answers.put(Anamnesis.Question.valueOf(q), v));
        return new Anamnesis(UUID.fromString(customer), version, values(goals, Vocabulary.Goal.class),
                Vocabulary.Level.valueOf(level), sessionsPerWeek, minutesPerSession,
                values(equipment, Vocabulary.Equipment.class), values(conditions, Vocabulary.Contraindication.class),
                injuries, answers, medications, notes, new Anamnesis.Consent(consentAt, consentText), submittedAt,
                reviewedAt == null ? null : new Anamnesis.Review(reviewedBy, reviewedAt, reviewNotes));
    }

    private static <E extends Enum<E>> List<String> names(Set<E> values) {
        return values.stream().map(Enum::name).sorted().toList();
    }

    private static <E extends Enum<E>> Set<E> values(List<String> names, Class<E> type) {
        if (names == null || names.isEmpty()) return EnumSet.noneOf(type);
        return names.stream().map(n -> Enum.valueOf(type, n)).collect(Collectors.toCollection(() -> EnumSet.noneOf(type)));
    }
}
