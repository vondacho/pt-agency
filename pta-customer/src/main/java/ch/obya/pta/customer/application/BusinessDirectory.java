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
     * @param workspace       its coach workspace's host; null when it has none of its own
     * @param backOffice      its back office's host; null when it has none of its own
     */
    record Business(String name, String host, List<String> languages, String defaultLanguage, String email, boolean demo,
                    String workspace, String backOffice) {
        public Business(String name, String host, List<String> languages, String defaultLanguage, String email, boolean demo) {
            this(name, host, languages, defaultLanguage, email, demo, null, null);
        }

        /** The language a client last used on the site; its first one when not known, or no longer offered. */
        public String languageOf(String spoken) {
            return spoken != null && languages.contains(spoken) ? spoken : defaultLanguage;
        }
    }

    /** The current business; fails with {@code CustomerProblem.ServiceUnavailable}. */
    Uni<Business> current();
}
