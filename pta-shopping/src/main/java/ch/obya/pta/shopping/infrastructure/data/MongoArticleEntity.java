package ch.obya.pta.shopping.infrastructure.data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bson.codecs.pojo.annotations.BsonId;
import org.bson.conversions.Bson;

import com.mongodb.client.model.Filters;

import io.quarkus.mongodb.panache.common.MongoEntity;
import io.quarkus.mongodb.panache.reactive.ReactivePanacheMongoEntityBase;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.util.search.AttributeFilter;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.AppointmentDetails;
import ch.obya.pta.shopping.domain.vo.CourseDetails;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;
import ch.obya.pta.shopping.domain.vo.Translation;

/** An article: one document, whose id is the article's (a UUID, as a string). */
@MongoEntity(collection = "article")
public class MongoArticleEntity extends ReactivePanacheMongoEntityBase {

    @BsonId
    public String id;
    /** The business the article belongs to (see pta-common's TenantId). */
    public String tenantId;
    public String name;
    public String description;
    public LocalDate validFrom;
    public LocalDate validTo;
    public Double price;
    public Integer quotaMin;
    public Integer quotaMax;
    /** Tags describing what the article is (e.g. SESSION, COURSE, SUBSCRIPTION). */
    public Set<String> profile = new HashSet<>();
    /** Tags of the articles a subscription or pass gives access to. */
    public Set<String> grants = new HashSet<>();

    // course details, for session articles
    public String level;
    public String prerequisites;
    public String whatToBring;
    public Integer cancellationHours;
    public List<String> objectives = new ArrayList<>();

    // appointment details, for services booked in the coach's free slots
    public Integer appointmentMinutes;
    /** the programme template sold, for a PROGRAM article */
    public String program;

    /** for a PRODUCT article: none is left for now; null: some are */
    public Boolean soldOut;
    public List<FormatDocument> appointmentFormats;
    public Integer maxPeople;
    public Boolean equipmentIncluded;

    /** the words translated, by language */
    public Map<String, TranslationDocument> translations;

    /** An article's words in another language; null: not translated. */
    public static class TranslationDocument {
        public String name;
        public String description;
        public List<String> objectives;
        public String level;
        public String prerequisites;
        public String whatToBring;

        Translation toDomain() {
            return new Translation(name, description, objectives, level, prerequisites, whatToBring);
        }
    }

    /** A format of an appointment service and its price. */
    public static class FormatDocument {
        public AppointmentDetails.Format format;
        public double price;
    }

    static Bson inProfile(Set<String> tags) {
        return Filters.in("profile", tags);
    }

    static Bson byCriteria(Map<String, List<AttributeFilter>> criteria) {
        return MongoCriteria.filter(criteria, MongoArticleEntity::toDataField, MongoArticleEntity::toParameter);
    }

    private static Object toParameter(Object value) {
        return switch (value) {
            case ArticleId id -> id.id().toString();
            case UUID id -> id.toString();
            case Name name -> name.content();
            case Text text -> text.content();
            case Price price -> price.value();
            default -> value;
        };
    }

    private static String toDataField(String name) {
        return switch (name) {
            case "id" -> "_id";
            case "name", "price", "validFrom", "validTo" -> name;
            default -> throw new IllegalArgumentException("Unknown attribute: " + name);
        };
    }

    Article toDomain() {
        var article = new Article(
                new ArticleId(UUID.fromString(id)),
                new Name(name),
                new Text(description),
                new Validity(validFrom, validTo),
                toTags(profile),
                toTags(grants),
                quotaMin == null && quotaMax == null ? null : new Quota(quotaMin, quotaMax),
                new Price(price));
        if (hasCourse() || appointmentMinutes != null || program != null || soldOut != null || translations != null) {
            article.modify()
                    .translate(translations == null ? null : translations.entrySet().stream().collect(Collectors.toMap(
                            Map.Entry::getKey, e -> e.getValue().toDomain())))
                    .sells(program == null ? null : UUID.fromString(program))
                    .soldOut(soldOut)
                    .describe(hasCourse() ? new CourseDetails(objectives, level, prerequisites, whatToBring, cancellationHours) : null)
                    .offer(appointmentMinutes == null ? null : new AppointmentDetails(appointmentMinutes,
                            appointmentFormats == null ? List.of() : appointmentFormats.stream()
                                    .map(f -> new AppointmentDetails.FormatPrice(f.format, f.price)).toList(),
                            maxPeople == null ? 1 : maxPeople, Boolean.TRUE.equals(equipmentIncluded)))
                    .done();
        }
        // Rehydration is not a creation nor a modification: drop the events raised meanwhile.
        article.domainEvents();
        return article;
    }

    MongoArticleEntity set(ArticleId id, Article.State state) {
        this.id = id.id().toString();
        this.name = state.name().content();
        this.description = state.description().content();
        this.validFrom = state.validity().from();
        this.validTo = state.validity().to();
        this.price = state.price().value();
        this.quotaMin = state.quota() == null ? null : state.quota().min();
        this.quotaMax = state.quota() == null ? null : state.quota().max();
        this.profile = new HashSet<>(fromTags(state.profile()));
        this.grants = new HashSet<>(fromTags(state.grants()));
        var course = state.course();
        this.level = course == null ? null : course.level();
        this.prerequisites = course == null ? null : course.prerequisites();
        this.whatToBring = course == null ? null : course.whatToBring();
        this.cancellationHours = course == null ? null : course.cancellationHours();
        this.objectives = course == null ? new ArrayList<>() : new ArrayList<>(course.objectives());
        var appointment = state.appointment();
        this.appointmentMinutes = appointment == null ? null : appointment.durationMinutes();
        this.appointmentFormats = appointment == null ? null : appointment.formats().stream().map(f -> {
            var document = new FormatDocument();
            document.format = f.format();
            document.price = f.price();
            return document;
        }).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        this.maxPeople = appointment == null ? null : appointment.maxPeople();
        this.equipmentIncluded = appointment == null ? null : appointment.equipmentIncluded();
        this.program = state.program() == null ? null : state.program().toString();
        this.soldOut = state.soldOut() ? true : null;
        this.translations = state.translations().isEmpty() ? null : new HashMap<>();
        state.translations().forEach((language, t) -> {
            var document = new TranslationDocument();
            document.name = t.name();
            document.description = t.description();
            document.objectives = new ArrayList<>(t.objectives());
            document.level = t.level();
            document.prerequisites = t.prerequisites();
            document.whatToBring = t.whatToBring();
            this.translations.put(language, document);
        });
        return this;
    }

    private boolean hasCourse() {
        return level != null || prerequisites != null || whatToBring != null || cancellationHours != null
                || (objectives != null && !objectives.isEmpty());
    }

    private static Set<Tag> toTags(Set<String> tags) {
        return tags == null ? Set.of() : tags.stream().map(Tag::new).collect(Collectors.toSet());
    }

    private static Set<String> fromTags(Set<Tag> tags) {
        return tags == null ? Set.of() : tags.stream().map(Tag::name).collect(Collectors.toSet());
    }
}
