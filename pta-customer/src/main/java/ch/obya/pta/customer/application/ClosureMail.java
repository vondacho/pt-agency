package ch.obya.pta.customer.application;

import java.time.LocalDate;
import java.util.List;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.customer.domain.vo.Closure;

/** Tells a client, by e-mail, that their account is closed. */
public interface ClosureMail {

    /**
     * What the e-mail says.
     *
     * @param language  the one it is written in
     * @param by        who closed it: the same opens it again
     * @param cancelled their sessions cancelled, the titles in the letter's language
     * @param keptUntil the day their name and contact details are erased
     */
    record Letter(String language, Closure.By by, List<Closure.Lost> cancelled, LocalDate keptUntil) {
    }

    /** Fails when the mail server does not take the e-mail. */
    Uni<Void> send(Letter letter, String address, BusinessDirectory.Business business);
}
