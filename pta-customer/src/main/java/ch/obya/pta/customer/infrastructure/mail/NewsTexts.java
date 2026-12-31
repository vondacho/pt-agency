package ch.obya.pta.customer.infrastructure.mail;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.IntStream;

import ch.obya.pta.customer.application.NewsMail;
import ch.obya.pta.customer.domain.aggregate.News;

/**
 * What happened to a client's sessions, in words, in each of the portals' languages.
 *
 * @param what  what happened
 * @param note  what is to be known of every session: what it had cost, until when it can be cancelled; may be null
 * @param word  the business's own words, introduced; null without any
 */
public record NewsTexts(String language, String subject, String what, List<Item> sessions, String note, Word word, String see, String why) {

    /** A session; {@code before}: when and where it was; {@code coach}: who leads it now, if someone else did; {@code note}: what is to be known of this one only. */
    public record Item(String title, String when, String where, String before, String coach, String note) {
    }

    public record Word(String from, String text) {
    }

    /** A language's own words, with what is to be filled in ({@code %s}, {@code %d}). */
    private record Words(Locale locale, String day, String cancelledSubject, String cancelledSubjectMany, String cancelled, String cancelledMany,
                         String movedSubject, String movedSubjectMany, String moved, String movedMany,
                         String coachSubject, String coachSubjectMany, String coach, String coachMany, String nowWith,
                         String seatedSubject, String seated, String confirmedSubject, String confirmed,
                         String before, String word, String backOnPass, String refunded, String nothingTaken,
                         String notYetConfirmed, String stillWaiting, String cancellableUntil, String tooLate,
                         String see, String why) {
    }

    private static final Words EN = new Words(Locale.UK, "EEEE d MMMM uuuu",
            "Cancelled: %s, %s", "%d sessions cancelled at %s",
            "%s has cancelled this session:", "%s has cancelled these sessions:",
            "Changed: %s, %s", "%d sessions changed at %s",
            "%s has changed when or where this session takes place. It is now:", "%s has changed when or where these sessions take place. They are now:",
            "Another coach: %s, %s", "Another coach for %d sessions at %s",
            "At %s, someone else will lead this session:", "At %s, someone else will lead these sessions:", "Now with: %s",
            "You have a place: %s, %s", "A place is free at %s, and it is yours:",
            "Confirmed: %s, %s", "Enough people have signed up at %s: your session takes place.",
            "Before: %s", "A word from %s:",
            "What was taken from your pass is back on it.", "Your payment is being refunded in full.", "Nothing was charged.",
            "The session takes place once enough people have signed up. We will write to you then.",
            "You are still on the waiting list.",
            "You can cancel until %s.", "It is too late to cancel it on the site. If you cannot come, answer this e-mail.",
            "See My space", "You receive this e-mail because you signed up for this at %s.");

    private static final Words FR = new Words(Locale.forLanguageTag("fr-CH"), "EEEE d MMMM uuuu",
            "Annulée : %s, %s", "%d séances annulées chez %s",
            "%s a annulé cette séance :", "%s a annulé ces séances :",
            "Modifiée : %s, %s", "%d séances modifiées chez %s",
            "%s a changé le moment ou le lieu de cette séance. Voici le nouveau :", "%s a changé le moment ou le lieu de ces séances. Voici les nouveaux :",
            "Changement de coach : %s, %s", "Changement de coach pour %d séances chez %s",
            "Chez %s, quelqu’un d’autre donnera cette séance :", "Chez %s, quelqu’un d’autre donnera ces séances :", "Désormais avec : %s",
            "Vous avez une place : %s, %s", "Une place s’est libérée chez %s, elle est à vous :",
            "Confirmée : %s, %s", "Il y a assez d’inscriptions chez %s : votre séance a lieu.",
            "Avant : %s", "Un mot de %s :",
            "Ce qui avait été décompté est de retour sur votre carte.", "Votre paiement vous est entièrement remboursé.", "Rien n’a été décompté.",
            "La séance a lieu dès qu’il y a assez d’inscriptions. Nous vous écrirons alors.",
            "Vous êtes toujours en liste d’attente.",
            "Vous pouvez annuler jusqu’au %s.", "Il est trop tard pour annuler sur le site. Si vous ne pouvez pas venir, répondez à cet e-mail.",
            "Voir Mon espace", "Vous recevez cet e-mail à la suite de votre inscription chez %s.");

    private static final Words DE = new Words(Locale.forLanguageTag("de-CH"), "EEEE, d. MMMM uuuu",
            "Abgesagt: %s, %s", "%d Trainings bei %s abgesagt",
            "%s hat dieses Training abgesagt:", "%s hat diese Trainings abgesagt:",
            "Geändert: %s, %s", "%d Trainings bei %s geändert",
            "%s hat Zeit oder Ort dieses Trainings geändert. Neu gilt:", "%s hat Zeit oder Ort dieser Trainings geändert. Neu gilt:",
            "Coachwechsel: %s, %s", "Coachwechsel bei %d Trainings bei %s",
            "Bei %s leitet jemand anderes dieses Training:", "Bei %s leitet jemand anderes diese Trainings:", "Neu mit: %s",
            "Sie haben einen Platz: %s, %s", "Bei %s ist ein Platz frei geworden, er gehört Ihnen:",
            "Bestätigt: %s, %s", "Bei %s haben sich genug Personen angemeldet: Ihr Training findet statt.",
            "Bisher: %s", "Eine Nachricht von %s:",
            "Was abgezogen worden war, ist wieder auf Ihrer Karte.", "Ihre Zahlung wird Ihnen vollständig zurückerstattet.", "Es wurde nichts abgezogen.",
            "Das Training findet statt, sobald sich genug Personen angemeldet haben. Wir schreiben Ihnen dann.",
            "Sie sind weiterhin auf der Warteliste.",
            "Sie können bis %s stornieren.", "Auf der Website kann es nicht mehr storniert werden. Wenn Sie nicht kommen können, antworten Sie auf diese E-Mail.",
            "«Mein Bereich» öffnen", "Sie erhalten diese E-Mail, weil Sie sich bei %s angemeldet haben.");

    private static final Words ES = new Words(Locale.forLanguageTag("es-ES"), "EEEE d 'de' MMMM 'de' uuuu",
            "Cancelada: %s, %s", "%d sesiones canceladas en %s",
            "%s ha cancelado esta sesión:", "%s ha cancelado estas sesiones:",
            "Cambio: %s, %s", "%d sesiones cambiadas en %s",
            "%s ha cambiado el momento o el lugar de esta sesión. Ahora es:", "%s ha cambiado el momento o el lugar de estas sesiones. Ahora son:",
            "Cambio de coach: %s, %s", "Cambio de coach en %d sesiones de %s",
            "En %s, otra persona dirigirá esta sesión:", "En %s, otra persona dirigirá estas sesiones:", "Ahora con: %s",
            "Tienes plaza: %s, %s", "Ha quedado una plaza libre en %s, y es tuya:",
            "Confirmada: %s, %s", "Ya hay suficientes inscripciones en %s: tu sesión tendrá lugar.",
            "Antes: %s", "Un mensaje de %s:",
            "Lo que se había descontado vuelve a estar en tu bono.", "Te devolvemos el pago completo.", "No se ha descontado nada.",
            "La sesión tendrá lugar en cuanto haya suficientes inscripciones. Te escribiremos entonces.",
            "Sigues en la lista de espera.",
            "Puedes cancelar hasta el %s.", "Ya no se puede cancelar en el sitio. Si no puedes venir, responde a este correo.",
            "Ver Mi espacio", "Recibes este correo porque te inscribiste en %s.");

    private static final Words PT = new Words(Locale.forLanguageTag("pt-PT"), "EEEE, d 'de' MMMM 'de' uuuu",
            "Cancelada: %s, %s", "%d sessões canceladas em %s",
            "%s cancelou esta sessão:", "%s cancelou estas sessões:",
            "Alterada: %s, %s", "%d sessões alteradas em %s",
            "%s alterou o momento ou o local desta sessão. Agora é:", "%s alterou o momento ou o local destas sessões. Agora são:",
            "Mudança de coach: %s, %s", "Mudança de coach em %d sessões de %s",
            "Em %s, outra pessoa vai orientar esta sessão:", "Em %s, outra pessoa vai orientar estas sessões:", "Agora com: %s",
            "Tem um lugar: %s, %s", "Ficou um lugar livre em %s, e é seu:",
            "Confirmada: %s, %s", "Já há inscrições suficientes em %s: a sua sessão realiza-se.",
            "Antes: %s", "Uma mensagem de %s:",
            "O que tinha sido descontado está de volta ao seu cartão.", "O seu pagamento está a ser reembolsado na totalidade.", "Nada foi descontado.",
            "A sessão realiza-se assim que houver inscrições suficientes. Escrever-lhe-emos nessa altura.",
            "Continua na lista de espera.",
            "Pode cancelar até %s.", "Já não é possível cancelar no site. Se não puder vir, responda a este e-mail.",
            "Ver O meu espaço", "Recebe este e-mail porque se inscreveu em %s.");

    static NewsTexts of(NewsMail.Letter letter, String business, LocalDateTime now) {
        var w = words(letter.language());
        var first = letter.sessions().getFirst();
        var many = letter.sessions().size() > 1;
        var count = letter.sessions().size();
        var day = day(w, letter.kind() == News.Kind.MOVED && first.before() != null ? first.before().start() : first.now().start());
        var subject = switch (letter.kind()) {
            case CANCELLED -> many ? w.cancelledSubjectMany.formatted(count, business) : w.cancelledSubject.formatted(first.title(), day);
            case MOVED -> many ? w.movedSubjectMany.formatted(count, business) : w.movedSubject.formatted(first.title(), day);
            case COACH -> many ? w.coachSubjectMany.formatted(count, business) : w.coachSubject.formatted(first.title(), day);
            case SEATED -> w.seatedSubject.formatted(first.title(), day);
            case CONFIRMED -> w.confirmedSubject.formatted(first.title(), day);
        };
        var what = switch (letter.kind()) {
            case CANCELLED -> many ? w.cancelledMany : w.cancelled;
            case MOVED -> many ? w.movedMany : w.moved;
            case COACH -> many ? w.coachMany : w.coach;
            case SEATED -> w.seated;
            case CONFIRMED -> w.confirmed;
        };
        var notes = letter.sessions().stream().map(s -> note(w, letter.kind(), s, now)).toList();
        // said once when it is true of all
        var common = notes.stream().allMatch(n -> Objects.equals(n, notes.getFirst())) ? notes.getFirst() : null;
        var items = IntStream.range(0, count).mapToObj(i -> {
            var s = letter.sessions().get(i);
            return new Item(s.title(), when(w, s.now()), where(s.now()),
                    s.before() == null ? null : w.before.formatted(before(w, s)),
                    s.coach() == null || s.coach().isBlank() ? null : w.nowWith.formatted(s.coach()), common == null ? notes.get(i) : null);
        }).toList();
        return new NewsTexts(w.locale.getLanguage(), subject, what.formatted(business), items, common,
                letter.word() == null ? null : new Word(w.word.formatted(business), letter.word()), w.see, w.why.formatted(business));
    }

    private static Words words(String language) {
        return switch (language) {
            case "fr" -> FR;
            case "de" -> DE;
            case "es" -> ES;
            case "pt" -> PT;
            default -> EN;
        };
    }

    /** A day in full, as the language writes it. */
    static String day(String language, LocalDateTime at) {
        return day(words(language), at);
    }

    /** A day in full, from when until when. */
    static String when(String language, LocalDateTime start, LocalDateTime stop) {
        return when(words(language), new News.Moment(start, stop, null, null));
    }

    private static String note(Words w, News.Kind kind, NewsMail.Item s, LocalDateTime now) {
        if (kind == News.Kind.CANCELLED) {
            return s.paid() == null ? null : switch (s.paid()) {
                case PASS -> w.backOnPass;
                case ONLINE -> w.refunded;
                case NOTHING -> w.nothingTaken;
            };
        }
        return switch (s.status()) {
            case WAITING -> w.stillWaiting;
            case PREBOOKED -> w.notYetConfirmed;
            case null -> null;
            case BOOKED -> s.cancellableUntil() == null ? null
                    : s.cancellableUntil().isAfter(now) ? w.cancellableUntil.formatted(day(w, s.cancellableUntil()) + ", " + time(w, s.cancellableUntil()))
                    : w.tooLate;
        };
    }

    /** Only what changed of where, the time in any case: that is what one looks for. */
    private static String before(Words w, NewsMail.Item s) {
        var before = s.before();
        return when(w, before) + (Objects.equals(where(before), where(s.now())) || where(before) == null ? "" : ", " + where(before));
    }

    private static String when(Words w, News.Moment m) {
        return day(w, m.start()) + ", " + time(w, m.start()) + (m.stop() == null ? "" : "–" + time(w, m.stop()));
    }

    private static String where(News.Moment m) {
        if (m.place() == null || m.place().isBlank()) return m.address();
        return m.address() == null || m.address().isBlank() || m.place().contains(m.address()) ? m.place() : m.place() + ", " + m.address();
    }

    private static String day(Words w, LocalDateTime at) {
        var day = DateTimeFormatter.ofPattern(w.day, w.locale).format(at);
        return w == FR && at.getDayOfMonth() == 1 ? day.replaceFirst(" 1 ", " 1er ") : day;
    }

    private static String time(Words w, LocalDateTime at) {
        return DateTimeFormatter.ofPattern("HH:mm", w.locale).format(at);
    }
}
