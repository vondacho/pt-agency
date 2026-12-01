package ch.obya.pta.shopping.domain.vo;

import java.util.List;

import ch.obya.pta.shopping.domain.util.ArticleProblem;

import static ch.obya.pta.common.domain.util.CommonProblem.ifThrow;

/**
 * A service booked as an appointment in a free slot of the coach (personal training), rather than a seat in a
 * scheduled session.
 *
 * @param durationMinutes   how long a session lasts
 * @param formats           where it can take place, each with its price for the whole session
 * @param maxPeople         how many people may train together (1 to 4), sharing the price
 * @param equipmentIncluded the coach brings the equipment
 */
public record AppointmentDetails(int durationMinutes, List<FormatPrice> formats, int maxPeople, boolean equipmentIncluded) {

    public static final int MAX_PEOPLE = 4;

    /** At the client's home, remotely (video), or in a gym. */
    public enum Format {
        HOME, REMOTE, GYM
    }

    public record FormatPrice(Format format, double price) {
        public FormatPrice {
            ifThrow(() -> format == null || price < 0, ArticleProblem.AppointmentInvalid.toException("a format with a price"));
        }
    }

    public AppointmentDetails {
        formats = formats == null ? List.of() : List.copyOf(formats);
        var duration = durationMinutes;
        var people = maxPeople == 0 ? 1 : maxPeople;
        var offered = formats;
        maxPeople = people;
        ifThrow(() -> duration < 15 || duration > 8 * 60, ArticleProblem.AppointmentInvalid.toException("a duration of 15 minutes to 8 hours"));
        ifThrow(() -> offered.isEmpty(), ArticleProblem.AppointmentInvalid.toException("at least one format"));
        ifThrow(() -> offered.stream().map(FormatPrice::format).distinct().count() < offered.size(),
                ArticleProblem.AppointmentInvalid.toException("one price per format"));
        ifThrow(() -> people < 1 || people > MAX_PEOPLE, ArticleProblem.AppointmentInvalid.toException("1 to 4 people"));
    }
}
