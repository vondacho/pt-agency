package ch.obya.pta.shopping.infrastructure.data;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import java.util.function.Supplier;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import io.quarkus.test.vertx.UniAsserter;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Quota;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.common.tenant.TenantId;
import ch.obya.pta.common.tenant.Tenants;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.repository.ArticleRepository;
import ch.obya.pta.shopping.domain.vo.ArticleId;
import ch.obya.pta.shopping.domain.vo.Price;
import ch.obya.pta.shopping.domain.vo.Tag;
import ch.obya.pta.shopping.domain.vo.Translation;

import static ch.obya.pta.common.util.search.AttributeFilter.equal;
import static org.assertj.core.api.Assertions.assertThat;

/** The storage built (PostgreSQL; MongoDB with the profile mongodb): same behaviour. */
@QuarkusTest
class ArticleRepositoryAdapterTest {

    static final ArticleId UNLIMITED_PASS = new ArticleId(java.util.UUID.fromString("50000000-0000-0000-0000-000000000001"));
    static final ArticleId PT_10X = new ArticleId(java.util.UUID.fromString("50000000-0000-0000-0000-000000000002"));

    @Inject
    ArticleRepository repository;

    @Inject
    Tenants tenants;

    private <T> Uni<T> asFrancois(Supplier<Uni<T>> work) {
        return tenants.run(TenantId.of("francois-marques"), work);
    }

    private static Article article(String name, Set<Tag> profile, Set<Tag> grants, Quota quota) {
        return new Article(new Name(name), new Text("description of " + name),
                new Validity(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)),
                profile, grants, quota, new Price(42.5));
    }

    @RunOnVertxContext
    @Test
    void saved_article_should_be_found_with_the_same_state_and_without_creation_event(UniAsserter asserter) {
        var article = article("Yoga " + System.nanoTime(),
                Set.of(Tag.Default.SESSION.toTag(), Tag.Default.COURSE.toTag()), Set.of(), Quota.of(1, 12));
        article.modify().translate(Map.of("en", new Translation("Yoga for all", null), "de", new Translation("Yoga", "Für alle", List.of("Atmen", "Dehnen"), "Alle", "Ab 16", "Eine Matte"))).done();
        article.domainEvents();

        asserter.assertThat(
                () -> asFrancois(() -> repository.save(article).flatMap(repository::findOne)),
                found -> {
                    assertThat(found.id()).isEqualTo(article.id());
                    assertThat(found.state()).isEqualTo(article.state());
                    assertThat(found.domainEvents()).isEmpty();
                });
    }

    @RunOnVertxContext
    @Test
    void updated_tags_should_replace_the_previous_ones(UniAsserter asserter) {
        var article = article("Pilates " + System.nanoTime(), Set.of(Tag.Default.SESSION.toTag()), Set.of(), null);

        asserter.execute(() -> asFrancois(() -> repository.save(article)));
        asserter.execute(() -> article.modify().tag(Set.of(Tag.Default.COURSE.toTag()), Set.of(Tag.Default.SAUNA.toTag())).done());
        asserter.assertThat(
                () -> asFrancois(() -> repository.save(article.id(), article.state()).flatMap(repository::findOne)),
                found -> {
                    assertThat(found.state().profile()).containsExactly(Tag.Default.COURSE.toTag());
                    assertThat(found.state().grants()).containsExactly(Tag.Default.SAUNA.toTag());
                    assertThat(found.state().quota()).isNull();
                });
    }

    @RunOnVertxContext
    @Test
    void articles_should_be_found_by_profile_tags(UniAsserter asserter) {
        asserter.assertThat(
                () -> asFrancois(() -> repository.findAllInTags(Tag.Default.SUBSCRIPTION.toTag(), Tag.Default.PASS.toTag())),
                found -> assertThat(found).extracting(Article::id).contains(UNLIMITED_PASS, PT_10X));
    }

    @RunOnVertxContext
    @Test
    void articles_should_be_found_by_name(UniAsserter asserter) {
        asserter.assertThat(
                () -> asFrancois(() -> repository.findByCriteria(Map.of("name", List.of(equal(new Name("Unlimited pass")))))),
                found -> assertThat(found).extracting(Article::id).containsExactly(UNLIMITED_PASS));
    }

    @RunOnVertxContext
    @Test
    void articles_should_be_found_by_a_like_pattern_and_a_validity_range(UniAsserter asserter) {
        asserter.assertThat(
                () -> asFrancois(() -> repository.findByCriteria(Map.of(
                        "name", List.of(ch.obya.pta.common.util.search.AttributeFilter.like(new Name("%pass"))),
                        "validFrom", List.of(ch.obya.pta.common.util.search.AttributeFilter.lessThanOrEqual(LocalDate.now()))))),
                found -> assertThat(found).extracting(a -> a.state().name().content())
                        .contains("Unlimited pass", "Monthly group pass", "Summer pass")
                        .doesNotContain("Personal training 10x"));
    }

    @RunOnVertxContext
    @Test
    void removed_article_should_not_be_found(UniAsserter asserter) {
        var article = article("Boxing " + System.nanoTime(), Set.of(Tag.Default.SESSION.toTag()), Set.of(), null);
        asserter.execute(() -> asFrancois(() -> repository.save(article)));
        asserter.execute(() -> asFrancois(() -> repository.remove(article.id())));
        asserter.assertThat(() -> asFrancois(() -> repository.findOne(article.id())), found -> assertThat(found).isNull());
    }

    @RunOnVertxContext
    @Test
    void unknown_article_should_not_be_found(UniAsserter asserter) {
        asserter.assertThat(() -> asFrancois(() -> repository.findOne(ArticleId.create())), found -> assertThat(found).isNull());
    }

    @RunOnVertxContext
    @Test
    void course_details_should_be_kept_with_the_objectives_in_order(UniAsserter asserter) {
        var article = article("Spinning " + System.nanoTime(), Set.of(Tag.Default.SESSION.toTag(), Tag.Default.COURSE.toTag()), Set.of(), null);
        var course = new ch.obya.pta.shopping.domain.vo.CourseDetails(
                List.of("Warm up", "Intervals", "Cool down"), "All levels", "From 14 years", "Water", 12);
        article.modify().describe(course).done();

        asserter.assertThat(
                () -> asFrancois(() -> repository.save(article).flatMap(repository::findOne)),
                found -> {
                    assertThat(found.state().course()).isEqualTo(course);
                    assertThat(found.state().course().objectives()).containsExactly("Warm up", "Intervals", "Cool down");
                    assertThat(found.domainEvents()).isEmpty();
                });
    }
}
