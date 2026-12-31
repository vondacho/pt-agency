package ch.obya.pta.customer.infrastructure.mail;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import ch.obya.pta.customer.application.NewsMail.Item;
import ch.obya.pta.customer.application.NewsMail.Letter;
import ch.obya.pta.customer.domain.aggregate.News.Kind;
import ch.obya.pta.customer.domain.aggregate.News.Moment;
import ch.obya.pta.customer.domain.aggregate.News.Paid;
import ch.obya.pta.customer.domain.aggregate.News.Status;

import static org.assertj.core.api.Assertions.assertThat;

class NewsTextsTest {

    static final LocalDateTime MONDAY = LocalDateTime.of(2030, 1, 7, 18, 30);
    static final LocalDateTime TODAY = LocalDateTime.of(2030, 1, 5, 12, 0);

    static Moment at(LocalDateTime start) {
        return new Moment(start, start.plusHours(1), "Studio", "Rue du Lac 1");
    }

    static Item cancelled(LocalDateTime start, Paid paid) {
        return new Item("Yoga", at(start), null, Status.BOOKED, paid, null, null);
    }

    static NewsTexts written(Kind kind, String language, Item... sessions) {
        return NewsTexts.of(new Letter(kind, language, null, List.of(sessions)), "Studio Été", TODAY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "de", "es", "pt"})
    void nothing_is_left_to_fill_in_whatever_the_language(String language) {
        for (var kind : Kind.values()) {
            var one = new Item("Yoga", at(MONDAY), at(MONDAY.minusDays(1)), Status.BOOKED, kind == Kind.CANCELLED ? Paid.PASS : null, MONDAY.minusHours(12),
                    kind == Kind.COACH ? "Marco" : null);
            for (var texts : List.of(written(kind, language, one), written(kind, language, one, one))) {
                assertThat(texts.language()).isEqualTo(language);
                assertThat(texts.toString()).doesNotContain("%").doesNotContain(": null").contains("18:30–19:30");
                assertThat(texts.sessions()).allMatch(s -> kind == Kind.COACH ? s.coach().endsWith(": Marco") : s.coach() == null);
                assertThat(texts.note()).isNotBlank();
            }
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"en|Monday 7 January 2030", "fr|lundi 7 janvier 2030", "de|Montag, 7. Januar 2030", "es|lunes 7 de enero de 2030",
            "pt|segunda-feira, 7 de janeiro de 2030"})
    void the_day_is_written_as_people_do(String language, String day) {
        assertThat(written(Kind.CONFIRMED, language, cancelled(MONDAY, null)).sessions().getFirst().when()).isEqualTo(day + ", 18:30–19:30");
    }

    @Test
    void the_first_of_the_month_in_french() {
        assertThat(written(Kind.CONFIRMED, "fr", cancelled(LocalDateTime.of(2027, 2, 1, 18, 30), null)).subject())
                .isEqualTo("Confirmée : Yoga, lundi 1er février 2027");
    }

    @Test
    void several_sessions_are_told_together_what_they_have_in_common_once() {
        var alike = written(Kind.CANCELLED, "en", cancelled(MONDAY, Paid.PASS), cancelled(MONDAY.plusWeeks(1), Paid.PASS));
        assertThat(alike.subject()).isEqualTo("2 sessions cancelled at Studio Été");
        assertThat(alike.note()).isEqualTo("What was taken from your pass is back on it.");
        assertThat(alike.sessions()).hasSize(2).allMatch(s -> s.note() == null);

        var different = written(Kind.CANCELLED, "en", cancelled(MONDAY, Paid.PASS), cancelled(MONDAY.plusWeeks(1), Paid.NOTHING));
        assertThat(different.note()).isNull();
        assertThat(different.sessions()).extracting(NewsTexts.Item::note)
                .containsExactly("What was taken from your pass is back on it.", "Nothing was charged.");
    }

    @Test
    void an_unlimited_subscription_got_nothing_back() {
        assertThat(written(Kind.CANCELLED, "en", cancelled(MONDAY, null)).note()).isNull();
    }

    @Test
    void a_seat_still_to_be_confirmed_a_place_still_waited_for() {
        assertThat(written(Kind.SEATED, "en", new Item("Yoga", at(MONDAY), null, Status.PREBOOKED, null, null, null)).note())
                .isEqualTo("The session takes place once enough people have signed up. We will write to you then.");
        assertThat(written(Kind.MOVED, "en", new Item("Yoga", at(MONDAY), at(MONDAY.minusDays(1)), Status.WAITING, null, null, null)).note())
                .isEqualTo("You are still on the waiting list.");
    }

    @Test
    void too_late_to_cancel_on_the_site() {
        assertThat(written(Kind.SEATED, "en", new Item("Yoga", at(MONDAY), null, Status.BOOKED, null, TODAY, null)).note())
                .isEqualTo("It is too late to cancel it on the site. If you cannot come, answer this e-mail.");
    }

    @Test
    void moved_in_time_only_the_place_is_said_once() {
        var moved = written(Kind.MOVED, "en", new Item("Yoga", at(MONDAY), at(MONDAY.minusHours(1)), Status.BOOKED, null, null, null)).sessions().getFirst();
        assertThat(moved.where()).isEqualTo("Studio, Rue du Lac 1");
        assertThat(moved.before()).isEqualTo("Before: Monday 7 January 2030, 17:30–18:30");
    }
}
