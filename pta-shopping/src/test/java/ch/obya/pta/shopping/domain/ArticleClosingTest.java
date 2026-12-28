package ch.obya.pta.shopping.domain;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.Test;

import ch.obya.pta.common.domain.vo.Name;
import ch.obya.pta.common.domain.vo.Text;
import ch.obya.pta.common.domain.vo.Validity;
import ch.obya.pta.shopping.domain.aggregate.Article;
import ch.obya.pta.shopping.domain.vo.Price;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleClosingTest {

    private static final LocalDate TODAY = LocalDate.now();
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);

    @Test
    void yesterday_was_its_last_day_at_most() {
        assertThat(closed(TODAY.minusDays(9), null)).isEqualTo(new Validity(TODAY.minusDays(9), YESTERDAY));
        assertThat(closed(TODAY.minusDays(9), TODAY)).isEqualTo(new Validity(TODAY.minusDays(9), YESTERDAY));
        assertThat(closed(TODAY.minusDays(9), YESTERDAY)).isEqualTo(new Validity(TODAY.minusDays(9), YESTERDAY));
        assertThat(closed(TODAY.minusDays(9), TODAY.minusDays(5))).isEqualTo(new Validity(TODAY.minusDays(9), TODAY.minusDays(5)));
    }

    @Test
    void one_never_sold_before_today_never_is() {
        assertThat(closed(TODAY, null)).isEqualTo(new Validity(YESTERDAY, YESTERDAY));
        assertThat(closed(TODAY.plusDays(3), TODAY.plusDays(9))).isEqualTo(new Validity(YESTERDAY, YESTERDAY));
    }

    private static Validity closed(LocalDate from, LocalDate to) {
        return new Article(new Name("Pass"), new Text("-"), new Validity(from, to), Set.of(), Set.of(), null, new Price(10.0)).close().state().validity();
    }
}
