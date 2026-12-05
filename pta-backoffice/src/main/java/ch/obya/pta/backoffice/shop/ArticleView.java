package ch.obya.pta.backoffice.shop;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * An article as the back office shows and edits it.
 *
 * @param profile what the article is (e.g. SESSION, COURSE, SUBSCRIPTION, ONE_YEAR)
 * @param grants  the kinds of articles a subscription or pass gives access to
 * @param course  for session articles: objectives, level, prerequisites, what to bring, cancellation deadline
 * @param onSale  whether the article is on sale today (computed)
 * @param program for a programme (PROGRAM): the template it sells, pta-training's; the customer's own copy once bought
 */
public record ArticleView(UUID id, String name, String description, LocalDate validFrom, LocalDate validTo, Double price,
                          Set<String> profile, Set<String> grants, Integer quotaMin, Integer quotaMax, Course course,
                          Boolean onSale, UUID program) {

    public record Course(List<String> objectives, String level, String prerequisites, String whatToBring, Integer cancellationHours) {
    }

    static ArticleView from(ShoppingClient.Article a, LocalDate today) {
        var from = a.validity() == null ? null : a.validity().from();
        var to = a.validity() == null ? null : a.validity().to();
        var c = a.course();
        return new ArticleView(a.id() == null ? null : a.id().id(), text(a.name()), text(a.description()), from, to,
                a.price() == null ? null : a.price().value(), names(a.profile()), names(a.grants()),
                a.quota() == null ? null : a.quota().min(), a.quota() == null ? null : a.quota().max(),
                c == null ? null : new Course(c.objectives(), c.level(), c.prerequisites(), c.whatToBring(), c.cancellationHours()),
                from != null && !from.isAfter(today) && (to == null || !to.isBefore(today)), a.program());
    }

    /** pta-shopping's representation; a quota without minimum nor maximum, or an empty course, is left out. */
    ShoppingClient.Article toArticle() {
        var hasCourse = course != null && (course.level() != null || course.prerequisites() != null || course.whatToBring() != null
                || course.cancellationHours() != null || (course.objectives() != null && !course.objectives().isEmpty()));
        return new ShoppingClient.Article(null,
                name == null ? null : new ShoppingClient.Content(name.trim()),
                description == null ? null : new ShoppingClient.Content(description.trim()),
                new ShoppingClient.Validity(validFrom, validTo),
                price == null ? null : new ShoppingClient.Price(price),
                tags(profile), tags(grants),
                quotaMin == null && quotaMax == null ? null : new ShoppingClient.Quota(quotaMin, quotaMax),
                hasCourse ? new ShoppingClient.Course(course.objectives() == null ? List.of() : course.objectives(), course.level(),
                        course.prerequisites(), course.whatToBring(), course.cancellationHours()) : null,
                program);
    }

    private static String text(ShoppingClient.Content content) {
        return content == null ? null : content.content();
    }

    private static Set<String> names(Set<ShoppingClient.Tag> tags) {
        return tags == null ? Set.of() : tags.stream().map(ShoppingClient.Tag::name).collect(Collectors.toCollection(TreeSet::new));
    }

    private static Set<ShoppingClient.Tag> tags(Set<String> names) {
        return names == null ? Set.of() : names.stream().map(String::trim).filter(n -> !n.isEmpty())
                .map(n -> new ShoppingClient.Tag(n.toUpperCase())).collect(Collectors.toSet());
    }
}
