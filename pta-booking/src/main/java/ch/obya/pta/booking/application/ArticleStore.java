package ch.obya.pta.booking.application;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.booking.domain.vo.ArticleId;

public interface ArticleStore {

    Multi<ArticleId> eligibleSubscriptionsFor(ArticleId session);

    /**
     * Hours before the start until which a booked seat can be cancelled, as set on the course; a null item when the
     * course has no deadline. Fails with {@code BookingProblem.ServiceUnavailable} when pta-shopping cannot answer.
     */
    Uni<Integer> cancellationHoursOf(ArticleId article);

    /**
     * The terms of a service booked as an appointment; a null item for other articles. Fails with
     * {@code BookingProblem.ServiceUnavailable} when pta-shopping cannot answer.
     */
    Uni<AppointmentTerms> appointmentOf(ArticleId article);

    /**
     * @param title     the service's name, the session's title
     * @param formats   where it can take place
     * @param maxPeople how many may train together
     */
    record AppointmentTerms(String title, java.time.Duration duration, java.util.Set<ch.obya.pta.booking.domain.vo.Format> formats,
                            int maxPeople) {
    }
}
