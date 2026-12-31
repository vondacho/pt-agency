package ch.obya.pta.shopping.domain.aggregate;

import ch.obya.pta.common.domain.entity.BaseEntity;
import ch.obya.pta.common.domain.util.CommonProblem;
import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.shopping.domain.event.ArticleCreated;
import ch.obya.pta.shopping.domain.event.ArticleModified;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.AppointmentDetails;
import ch.obya.pta.shopping.domain.vo.Content;
import ch.obya.pta.shopping.domain.vo.CourseDetails;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;
import ch.obya.pta.shopping.domain.vo.Translation;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.Accessors;
import lombok.experimental.FieldDefaults;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ch.obya.pta.common.domain.util.CommonProblem.ifNullThrow;

@Accessors(fluent = true)
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@Getter
public class Article extends BaseEntity<Article, ArticleId, Article.State> {

    @lombok.Builder(builderClassName = "Builder", toBuilder = true, access = AccessLevel.PRIVATE)
    public record State(
            Name name,
            Text description,
            Validity validity,
            Price price,
            Set<Tag> profile,
            Set<Tag> grants,
            Quota quota,
            /* what a course (session article) is about; absent for other articles */
            CourseDetails course,
            /* booked as an appointment in the coach's free slots (personal training); absent for other articles */
            AppointmentDetails appointment,
            /* the programme template sold (pta-training's), for a PROGRAM article; absent for other articles */
            java.util.UUID program,
            /* a product (PRODUCT) none is left of for now: shown, not sold; false for other articles */
            boolean soldOut,
            /* the pack of exercises sold (pta-training's), for an EXERCISES article; absent for other articles */
            java.util.UUID pack,
            /* what a digital product (DIGITAL) gives access to, in order; never null */
            List<Content> contents,
            /* to whom a product, digital product or pack is offered; never null */
            ch.obya.pta.shopping.domain.vo.Market market,
            /* the words translated, by language; never null */
            Map<String, Translation> translations) {

        public State {
            ifNullThrow(name, CommonProblem.AttributeNotNull.toException("Article.name"));
            ifNullThrow(description, CommonProblem.AttributeNotNull.toException("Article.description"));
            ifNullThrow(validity, CommonProblem.AttributeNotNull.toException("Article.validity"));
            ifNullThrow(price, CommonProblem.AttributeNotNull.toException("Article.price"));
            soldOut = soldOut && profile != null && profile.contains(Tag.Default.PRODUCT.toTag());
            market = (market == null ? ch.obya.pta.shopping.domain.vo.Market.CLIENTS : market).of(profile);
            contents = contents == null ? List.of() : List.copyOf(contents);
            translations = Translation.byLanguage(translations);
        }
    }

    public Article(ArticleId id, Name name, Text description, Validity validity, Set<Tag> profile, Set<Tag> grants, Quota quota, Price price) {
        super(id, new State(name, description, validity, price, profile, grants, quota, null, null, null, false, null, null, null, null));
        andEvent(new ArticleCreated(id));
    }

    public Article(Name name, Text description, Validity validity, Set<Tag> profile, Set<Tag> grants, Quota quota, Price price) {
        this(ArticleId.create(), name, description, validity, profile, grants, quota, price);
    }

    /** The name as it is written: there is one, without spaces around. Checked when it is set: what was stored before stays readable. */
    public static Name checkName(Name name) {
        if (name == null || name.content().isBlank()) throw ch.obya.pta.shopping.domain.util.ArticleProblem.NameMissing.toException().get();
        return new Name(name.content().strip()).standardize();
    }

    /** Nothing is sold below zero; free is a price. Checked when it is set: what was stored before stays readable. */
    public static void checkPrice(Price price) {
        if (price != null && (price.value() == null || !(price.value() >= 0))) {
            throw ch.obya.pta.shopping.domain.util.ArticleProblem.PriceInvalid.toException(price.value()).get();
        }
    }

    /** A PROGRAM article names the template it sells; no other article does. */
    public static void checkProgram(Set<Tag> profile, java.util.UUID program) {
        var isProgram = profile != null && profile.contains(Tag.Default.PROGRAM.toTag());
        if (isProgram && program == null) throw ch.obya.pta.shopping.domain.util.ArticleProblem.ProgramInvalid.toException("names the template it sells").get();
        if (!isProgram && program != null) throw ch.obya.pta.shopping.domain.util.ArticleProblem.ProgramInvalid.toException("article is tagged PROGRAM").get();
    }

    /** An EXERCISES article names the pack it sells; no other article does. */
    public static void checkPack(Set<Tag> profile, java.util.UUID pack) {
        var isPack = profile != null && profile.contains(Tag.Default.EXERCISES.toTag());
        if (isPack && pack == null) throw ch.obya.pta.shopping.domain.util.ArticleProblem.PackInvalid.toException("article names the pack it sells").get();
        if (!isPack && pack != null) throw ch.obya.pta.shopping.domain.util.ArticleProblem.PackInvalid.toException("article is tagged EXERCISES").get();
    }

    @Override
    protected Article.State cloneState() {
        return state.toBuilder().build();
    }

    /** No longer sold, from now on: yesterday was its last day at most; one that ended before keeps its days. */
    public Article close() {
        var yesterday = LocalDate.now().minusDays(1);
        var days = state.validity();
        if (days.to() != null && !days.to().isAfter(yesterday)) return this;
        state = state.toBuilder().validity(new Validity(days.from().isAfter(yesterday) ? yesterday : days.from(), yesterday)).build();
        andEvent(new ArticleModified(id));
        return this;
    }

    public Article.Modifier modify() {
        return this.new Modifier();
    }

    public class Modifier {
        private final State.Builder stateBuilder = state.toBuilder();
        private LocalDate from = state.validity().from();
        private LocalDate to = state.validity().to();

        public Modifier rename(Name name, Text description) {
            if (name != null) stateBuilder.name(checkName(name));
            if (description != null) stateBuilder.description(description);
            return this;
        }

        /** Replaces the translations, by language; null: keeps them. */
        public Modifier translate(Map<String, Translation> translations) {
            if (translations != null) stateBuilder.translations(translations);
            return this;
        }

        public Modifier price(Price price) {
            checkPrice(price);
            if (price != null) stateBuilder.price(price);
            return this;
        }

        /** On sale from that day; the days on sale are checked together, once done. */
        public Modifier openOn(LocalDate date) {
            if (date != null) from = date;
            return this;
        }

        /** On sale until that day (included). */
        public Modifier closeOn(LocalDate date) {
            if (date != null) to = date;
            return this;
        }

        /** Replaces the days on sale: without a last day, it is on sale for good. */
        public Modifier sellDuring(Validity validity) {
            from = validity.from();
            to = validity.to();
            return this;
        }

        public Modifier tag(Set<Tag> profile, Set<Tag> grants) {
            if (profile != null) stateBuilder.profile(profile);
            if (grants != null) stateBuilder.grants(grants);
            return this;
        }

        /** Replaces the quota of sessions; null: none. */
        public Modifier reallocate(Quota quota) {
            stateBuilder.quota(quota);
            return this;
        }

        /** Describes the course: objectives, level, prerequisites, what to bring, cancellation deadline. */
        public Modifier describe(CourseDetails course) {
            stateBuilder.course(course);
            return this;
        }

        /** Makes the article an appointment service, or a regular one again (null). */
        public Modifier offer(AppointmentDetails appointment) {
            stateBuilder.appointment(appointment);
            return this;
        }

        /** Makes the article a programme sold (a template of pta-training's), or a regular one again (null). */
        public Modifier sells(java.util.UUID program) {
            stateBuilder.program(program);
            return this;
        }

        /** Makes the article a pack of exercises sold (one of pta-training's), or a regular one again (null). */
        public Modifier sellsPack(java.util.UUID pack) {
            stateBuilder.pack(pack);
            return this;
        }

        /** Replaces what a digital product gives access to; null: keeps it. */
        public Modifier contents(List<Content> contents) {
            if (contents != null) stateBuilder.contents(contents);
            return this;
        }

        /** Gives access to one thing more, after the others: only a digital product does. */
        public Modifier add(Content content) {
            if (state.profile() == null || !state.profile().contains(Tag.Default.DIGITAL.toTag())) {
                throw ch.obya.pta.shopping.domain.util.ArticleProblem.ContentInvalid.toException("Only a digital product holds files and links").get();
            }
            if (state.contents().size() >= Content.MAX_COUNT) {
                throw ch.obya.pta.shopping.domain.util.ArticleProblem.ContentInvalid.toException("At most %d files and links per product".formatted(Content.MAX_COUNT)).get();
            }
            stateBuilder.contents(java.util.stream.Stream.concat(state.contents().stream(), java.util.stream.Stream.of(content)).toList());
            return this;
        }

        public Modifier withdraw(java.util.UUID content) {
            stateBuilder.contents(state.contents().stream().filter(c -> !c.id().equals(content)).toList());
            return this;
        }

        /** Says whether a product is sold out; null: keeps what is known. No other article is ever sold out. */
        public Modifier soldOut(Boolean soldOut) {
            if (soldOut != null) stateBuilder.soldOut(soldOut);
            return this;
        }

        /** To whom it is offered (customers, other businesses at which price); null: keeps what is known. */
        public Modifier market(ch.obya.pta.shopping.domain.vo.Market market) {
            if (market != null) stateBuilder.market(market);
            return this;
        }

        public Modifier consume(int count) {
            stateBuilder.quota(state.quota.consume(count));
            return this;
        }

        public void done() {
            var next = stateBuilder.validity(new Validity(from, to)).build();
            checkProgram(next.profile(), next.program());
            checkPack(next.profile(), next.pack());
            state = next;
            andEvent(new ArticleModified(id));
        }
    }

}

