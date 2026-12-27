package ch.obya.pta.customer.application;

import java.util.List;

import io.smallrye.mutiny.Uni;

/** The businesses of the platform (pta-tenant). */
public interface BusinessDirectory {

    /**
     * @param host            its site's host; null when it has none
     * @param languages       those its site offers
     * @param email           where to answer it; null when it gives none
     * @param demo            a demonstration one: it sends no e-mail
     */
    record Business(String name, String host, List<String> languages, String defaultLanguage, String email, boolean demo) {
    }

    /** The current business; fails with {@code CustomerProblem.ServiceUnavailable}. */
    Uni<Business> current();
}
