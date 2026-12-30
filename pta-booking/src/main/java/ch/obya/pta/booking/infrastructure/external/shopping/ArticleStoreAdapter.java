package ch.obya.pta.booking.infrastructure.external.shopping;

import java.util.List;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;

import org.eclipse.microprofile.rest.client.annotation.RegisterProvider;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;

import ch.obya.pta.common.caller.CallerSignature;
import ch.obya.pta.booking.application.ArticleStore;
import ch.obya.pta.booking.domain.util.BookingProblem;
import ch.obya.pta.booking.domain.vo.ArticleId;

/**
 * Subscription articles giving access to a session's article, as defined by pta-shopping.
 */
@ApplicationScoped
public class ArticleStoreAdapter implements ArticleStore {

    @RestClient
    ArticleStoreRestClient client;

    @Override
    public Multi<ArticleId> eligibleSubscriptionsFor(ArticleId article) {
        return client.eligibleSubscriptions(article.id())
                .onFailure().transform(f -> BookingProblem.ServiceUnavailable.toException("pta-shopping", f.getMessage()).get())
                .onItem().transformToMulti(list -> Multi.createFrom().iterable(list));
    }

    @Override
    public Uni<Integer> cancellationHoursOf(ArticleId article) {
        return client.article(article.id())
                .map(a -> a.course() == null ? null : a.course().cancellationHours())
                .onFailure().transform(f -> BookingProblem.ServiceUnavailable.toException("pta-shopping", f.getMessage()).get());
    }

    @Override
    public Uni<AppointmentTerms> appointmentOf(ArticleId article) {
        return client.article(article.id())
                .map(a -> a.appointment() == null ? null : new AppointmentTerms(
                        a.name() == null ? "" : a.name().content(),
                        java.time.Duration.ofMinutes(a.appointment().durationMinutes()),
                        a.appointment().formats().stream().map(ArticleView.FormatPrice::format)
                                .collect(java.util.stream.Collectors.toUnmodifiableSet()),
                        a.appointment().maxPeople()))
                .onFailure(f -> f instanceof jakarta.ws.rs.WebApplicationException w && w.getResponse().getStatus() == 404)
                .recoverWithNull()
                .onFailure().transform(f -> BookingProblem.ServiceUnavailable.toException("pta-shopping", f.getMessage()).get());
    }

    /** The part of pta-shopping's article representation needed here. */
    public record ArticleView(Name name, Course course, Appointment appointment) {
        public record Name(String content) {
        }

        public record Course(Integer cancellationHours) {
        }

        public record Appointment(int durationMinutes, java.util.List<FormatPrice> formats, int maxPeople) {
        }

        public record FormatPrice(ch.obya.pta.booking.domain.vo.Format format, double price) {
        }
    }

    @Path("/articles")
    @org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders(ch.obya.pta.common.tenant.TenantHeadersFactory.class)
    @RegisterRestClient(configKey = "shopping")
    @RegisterProvider(CallerSignature.class)
    public interface ArticleStoreRestClient {
        @GET
        @Path("/{id}/subscriptions")
        Uni<List<ArticleId>> eligibleSubscriptions(@RestPath UUID id);

        @GET
        @Path("/{id}")
        Uni<ArticleView> article(@RestPath UUID id);
    }
}
