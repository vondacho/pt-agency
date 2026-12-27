package ch.obya.pta.shopping.infrastructure.data.postgresql;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.vo.AppointmentDetails;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.CourseDetails;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;
import ch.obya.pta.shopping.domain.vo.Translation;

/**
 * An article's state as stored: the JSON document of its row (table {@code shopping.article}). Its fields are the
 * document's: renaming one is a data migration.
 */
public class ArticleDocument {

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
    public List<Format> appointmentFormats;
    public Integer maxPeople;
    public Boolean equipmentIncluded;

    /** the programme template sold, for a PROGRAM article */
    public UUID program;

    /** for a PRODUCT article: none is left for now; null: some are */
    public Boolean soldOut;

    /** the words translated, by language */
    public Map<String, Translated> translations;

    /** An article's words in another language; null: not translated. */
    public static class Translated {
        public String name;
        public String description;
        public List<String> objectives;
        public String level;
        public String prerequisites;
        public String whatToBring;

        public Translated() {
        }

        public Translated(Translation t) {
            name = t.name();
            description = t.description();
            objectives = t.objectives();
            level = t.level();
            prerequisites = t.prerequisites();
            whatToBring = t.whatToBring();
        }

        Translation toDomain() {
            return new Translation(name, description, objectives, level, prerequisites, whatToBring);
        }
    }

    /** A format of an appointment service and its price. */
    public static class Format {
        public AppointmentDetails.Format format;
        public double price;

        public Format() {
        }

        public Format(AppointmentDetails.Format format, double price) {
            this.format = format;
            this.price = price;
        }
    }

    public Article toDomain(String id) {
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
                    .sells(program)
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

    public static ArticleDocument of(Article.State state) {
        var d = new ArticleDocument();
        d.name = state.name().content();
        d.description = state.description().content();
        d.validFrom = state.validity().from();
        d.validTo = state.validity().to();
        d.price = state.price().value();
        d.quotaMin = state.quota() == null ? null : state.quota().min();
        d.quotaMax = state.quota() == null ? null : state.quota().max();
        d.profile = new HashSet<>(fromTags(state.profile()));
        d.grants = new HashSet<>(fromTags(state.grants()));
        var course = state.course();
        if (course != null) {
            d.level = course.level();
            d.prerequisites = course.prerequisites();
            d.whatToBring = course.whatToBring();
            d.cancellationHours = course.cancellationHours();
            d.objectives = new ArrayList<>(course.objectives());
        }
        var appointment = state.appointment();
        if (appointment != null) {
            d.appointmentMinutes = appointment.durationMinutes();
            d.appointmentFormats = appointment.formats().stream().map(f -> new Format(f.format(), f.price()))
                    .collect(Collectors.toCollection(ArrayList::new));
            d.maxPeople = appointment.maxPeople();
            d.equipmentIncluded = appointment.equipmentIncluded();
        }
        d.program = state.program();
        d.soldOut = state.soldOut() ? true : null;
        if (!state.translations().isEmpty()) {
            d.translations = new TreeMap<>();
            state.translations().forEach((language, t) -> d.translations.put(language, new Translated(t)));
        }
        return d;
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
