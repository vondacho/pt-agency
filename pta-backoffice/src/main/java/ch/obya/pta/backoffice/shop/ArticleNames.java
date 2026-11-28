package ch.obya.pta.backoffice.shop;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.rest.client.inject.RestClient;

import io.smallrye.mutiny.Uni;

/** The names of the articles, to show them next to subscriptions and requests. */
@ApplicationScoped
public class ArticleNames {

    @RestClient
    ShoppingClient shopping;

    /** Article id → name; empty when pta-shopping cannot answer, so that the lists stay available. */
    public Uni<Map<UUID, String>> all() {
        return shopping.articles(null)
                .map(list -> list.stream().filter(a -> a.id() != null && a.name() != null)
                        .collect(Collectors.toMap(a -> a.id().id(), a -> a.name().content(), (a, b) -> a)))
                .onFailure().recoverWithItem(Map.of());
    }
}
