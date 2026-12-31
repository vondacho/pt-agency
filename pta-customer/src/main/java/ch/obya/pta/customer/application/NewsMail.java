package ch.obya.pta.customer.application;

import java.time.LocalDateTime;
import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.aggregate.News;

/** Tells a client, by e-mail, what happened to their sessions. */
public interface NewsMail {

    /**
     * What the e-mail says.
     *
     * @param language the one it is written in
     */
    record Letter(News.Kind kind, String language, String word, List<Item> sessions) {
    }

    /**
     * One of the sessions.
     *
     * @param title            in the letter's language, when it is an article's name translated
     * @param paid             what it had cost and was given back; null: nothing to say of it
     * @param cancellableUntil until when a booked seat can be given up; null: not known, or nothing to say of it
     * @param coach            who leads it now, when it was someone else before; null otherwise
     */
    record Item(String title, News.Moment now, News.Moment before, News.Status status, News.Paid paid, LocalDateTime cancellableUntil,
                String coach) {
    }

    /** Fails when the mail server does not take the e-mail. */
    Uni<Void> send(Letter letter, String address, BusinessDirectory.Business business);
}
