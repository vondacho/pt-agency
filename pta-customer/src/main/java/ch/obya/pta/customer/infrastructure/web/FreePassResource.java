package ch.obya.pta.customer.infrastructure.web;

import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;

import org.jboss.resteasy.reactive.ResponseStatus;
import org.jboss.resteasy.reactive.RestPath;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.application.CustomerService;
import ch.obya.pta.customer.domain.vo.ArticleId;
import ch.obya.pta.customer.domain.vo.CustomerId;

/** The free passes the business gives its customers. Internal API: who may give one is the back office's to check. */
@Produces({"application/json", "application/problem+json"})
@Path("/customers/{id}/free-passes")
public class FreePassResource {

    /** @param articleId the session the pass is for */
    public record NewFreePass(UUID articleId) {
    }

    @Inject
    CustomerService service;

    /** Gives a pass for one session of the article, valid one month from today; 409 while an unused one is held. */
    @POST
    @ResponseStatus(201)
    public Uni<SubscriptionDto> offer(@RestPath UUID id, NewFreePass input) {
        if (input == null || input.articleId() == null) {
            throw new BadRequestException("articleId is required");
        }
        return service.offerSession(new CustomerId(id), new ArticleId(input.articleId())).map(SubscriptionDto::from);
    }
}
