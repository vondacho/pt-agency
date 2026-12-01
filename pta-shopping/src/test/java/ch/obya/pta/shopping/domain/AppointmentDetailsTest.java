package ch.obya.pta.shopping.domain;

import java.util.List;

import org.junit.jupiter.api.Test;

import ch.obya.pta.common.domain.util.Problem;
import ch.obya.pta.shopping.domain.vo.AppointmentDetails;
import ch.obya.pta.shopping.domain.vo.AppointmentDetails.FormatPrice;

import static ch.obya.pta.shopping.domain.vo.AppointmentDetails.Format.GYM;
import static ch.obya.pta.shopping.domain.vo.AppointmentDetails.Format.HOME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppointmentDetailsTest {

    private static String code(Throwable e) {
        return ((Problem.Exception) e).code();
    }

    @Test
    void an_appointment_service_has_a_duration_formats_with_prices_and_up_to_four_people() {
        var details = new AppointmentDetails(60, List.of(new FormatPrice(HOME, 110), new FormatPrice(GYM, 90)), 0, true);
        assertThat(details.maxPeople()).isEqualTo(1);
        assertThat(details.formats()).extracting(FormatPrice::format).containsExactly(HOME, GYM);
    }

    @Test
    void it_is_refused_without_formats_with_a_format_twice_too_short_or_for_too_many_people() {
        assertThatThrownBy(() -> new AppointmentDetails(60, List.of(), 1, false))
                .satisfies(e -> assertThat(code(e)).isEqualTo("AppointmentInvalid"));
        assertThatThrownBy(() -> new AppointmentDetails(60, List.of(new FormatPrice(HOME, 1), new FormatPrice(HOME, 2)), 1, false))
                .satisfies(e -> assertThat(code(e)).isEqualTo("AppointmentInvalid"));
        assertThatThrownBy(() -> new AppointmentDetails(10, List.of(new FormatPrice(HOME, 1)), 1, false))
                .satisfies(e -> assertThat(code(e)).isEqualTo("AppointmentInvalid"));
        assertThatThrownBy(() -> new AppointmentDetails(60, List.of(new FormatPrice(HOME, 1)), 5, false))
                .satisfies(e -> assertThat(code(e)).isEqualTo("AppointmentInvalid"));
        assertThatThrownBy(() -> new FormatPrice(HOME, -1))
                .satisfies(e -> assertThat(code(e)).isEqualTo("AppointmentInvalid"));
    }
}
