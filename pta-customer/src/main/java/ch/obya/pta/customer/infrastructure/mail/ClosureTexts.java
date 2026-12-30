package ch.obya.pta.customer.infrastructure.mail;

import java.util.List;

import ch.obya.pta.customer.application.ClosureMail;
import ch.obya.pta.customer.domain.vo.Closure;

/**
 * An account is closed, in words, in each of the portals' languages.
 *
 * @param what      who closed it
 * @param cancelled what introduces the sessions cancelled; null without any
 * @param kept      what is erased, what is kept, and until when
 * @param back      how to come back
 * @param see       the site's link; null when it is of no use to come back
 */
public record ClosureTexts(String language, String subject, String what, String cancelled, List<Item> sessions, List<String> kept,
                           String back, String see, String why) {

    /** @param note what cancelling it gave back; null: nothing to say of it */
    public record Item(String title, String when, String note) {
    }

    private record Words(String subject, String byClient, String byOwner, String cancelled, String onPass, String refunded, String notCharged,
                         String tooLate, String profile, String passes, String until, String backByClient, String backByOwner, String see, String why) {
    }

    private static final Words EN = new Words("Your account at %s is closed",
            "As you asked, your account at %s is closed.", "%s has closed your account.",
            "These sessions, which you had booked, are cancelled:",
            "It is back on your pass.", "Your payment is being refunded in full.", "Nothing was charged.",
            "It was too late to cancel it: it is not given back.",
            "Your training profile, if you had filled one in, is erased.",
            "Your passes and subscriptions stay yours, but their time goes on and they are of no use while your account is closed.",
            "We keep your name and contact details until %s, then we erase them. Payments are kept without them.",
            "If you want to come back before then, sign in and open your account again.",
            "If you have a question, or want to come back, answer this e-mail: only %s can open your account again.",
            "Go to the site", "You receive this e-mail because you had an account at %s. If you did not expect it, answer it.");

    private static final Words FR = new Words("Votre compte chez %s est fermé",
            "Comme vous l’avez demandé, votre compte chez %s est fermé.", "%s a fermé votre compte.",
            "Ces séances, que vous aviez réservées, sont annulées :",
            "Elle est de retour sur votre carte.", "Votre paiement vous est entièrement remboursé.", "Rien n’a été décompté.",
            "Il était trop tard pour l’annuler : elle n’est pas rendue.",
            "Votre profil d’entraînement, si vous en aviez rempli un, est effacé.",
            "Vos cartes et abonnements restent à vous, mais leur durée continue de courir et ils ne servent pas tant que votre compte est fermé.",
            "Nous gardons votre nom et vos coordonnées jusqu’au %s, puis nous les effaçons. Les paiements sont gardés sans eux.",
            "Si vous voulez revenir d’ici là, connectez-vous et rouvrez votre compte.",
            "Si vous avez une question, ou voulez revenir, répondez à cet e-mail : seul %s peut rouvrir votre compte.",
            "Aller sur le site", "Vous recevez cet e-mail parce que vous aviez un compte chez %s. Si vous ne vous y attendiez pas, répondez-y.");

    private static final Words DE = new Words("Ihr Konto bei %s ist geschlossen",
            "Wie gewünscht ist Ihr Konto bei %s geschlossen.", "%s hat Ihr Konto geschlossen.",
            "Diese Trainings, die Sie gebucht hatten, sind abgesagt:",
            "Es ist wieder auf Ihrer Karte.", "Ihre Zahlung wird Ihnen vollständig zurückerstattet.", "Es wurde nichts abgezogen.",
            "Es war zu spät, um es zu stornieren: Es wird nicht gutgeschrieben.",
            "Ihr Trainingsprofil, falls Sie eines ausgefüllt hatten, ist gelöscht.",
            "Ihre Karten und Abonnemente gehören weiterhin Ihnen, ihre Laufzeit geht aber weiter, und solange Ihr Konto geschlossen ist, können sie nicht genutzt werden.",
            "Wir behalten Ihren Namen und Ihre Kontaktdaten bis %s, danach löschen wir sie. Zahlungen bleiben ohne diese Angaben erhalten.",
            "Wenn Sie bis dahin zurückkommen möchten, melden Sie sich an und öffnen Sie Ihr Konto wieder.",
            "Wenn Sie eine Frage haben oder zurückkommen möchten, antworten Sie auf diese E-Mail: Nur %s kann Ihr Konto wieder öffnen.",
            "Zur Website", "Sie erhalten diese E-Mail, weil Sie ein Konto bei %s hatten. Falls Sie sie nicht erwartet haben, antworten Sie darauf.");

    private static final Words ES = new Words("Tu cuenta en %s está cerrada",
            "Como has pedido, tu cuenta en %s está cerrada.", "%s ha cerrado tu cuenta.",
            "Estas sesiones, que habías reservado, están canceladas:",
            "Vuelve a estar en tu bono.", "Te devolvemos el pago completo.", "No se ha descontado nada.",
            "Era demasiado tarde para cancelarla: no se devuelve.",
            "Tu perfil de entrenamiento, si habías rellenado uno, está borrado.",
            "Tus bonos y suscripciones siguen siendo tuyos, pero su tiempo sigue corriendo y no sirven mientras tu cuenta esté cerrada.",
            "Guardamos tu nombre y tus datos de contacto hasta el %s; después los borramos. Los pagos se guardan sin ellos.",
            "Si quieres volver antes, inicia sesión y vuelve a abrir tu cuenta.",
            "Si tienes una pregunta, o quieres volver, responde a este correo: solo %s puede volver a abrir tu cuenta.",
            "Ir al sitio", "Recibes este correo porque tenías una cuenta en %s. Si no lo esperabas, respóndelo.");

    private static final Words PT = new Words("A sua conta em %s está fechada",
            "Como pediu, a sua conta em %s está fechada.", "%s fechou a sua conta.",
            "Estas sessões, que tinha reservado, estão canceladas:",
            "Está de volta ao seu cartão.", "O seu pagamento está a ser reembolsado na totalidade.", "Nada foi descontado.",
            "Era demasiado tarde para a cancelar: não é devolvida.",
            "O seu perfil de treino, se tinha preenchido um, está apagado.",
            "Os seus cartões e assinaturas continuam a ser seus, mas o prazo continua a correr e não servem enquanto a sua conta estiver fechada.",
            "Guardamos o seu nome e contactos até %s; depois apagamo-los. Os pagamentos são guardados sem eles.",
            "Se quiser voltar antes disso, inicie sessão e volte a abrir a sua conta.",
            "Se tiver uma pergunta, ou quiser voltar, responda a este e-mail: só %s pode voltar a abrir a sua conta.",
            "Ir para o site", "Recebe este e-mail porque tinha uma conta em %s. Se não o esperava, responda-lhe.");

    static ClosureTexts of(ClosureMail.Letter letter, String business) {
        var w = switch (letter.language()) {
            case "fr" -> FR;
            case "de" -> DE;
            case "es" -> ES;
            case "pt" -> PT;
            default -> EN;
        };
        var byClient = letter.by() == Closure.By.CLIENT;
        var items = letter.cancelled().stream().map(s -> new Item(s.title(), NewsTexts.when(letter.language(), s.start(), s.stop()), switch (s.given()) {
            case PASS -> w.onPass;
            case PAYMENT -> w.refunded;
            case NOT_CHARGED -> w.notCharged;
            case TOO_LATE -> w.tooLate;
            case INCLUDED -> null;
        })).toList();
        return new ClosureTexts(letter.language(), w.subject.formatted(business), (byClient ? w.byClient : w.byOwner).formatted(business),
                items.isEmpty() ? null : w.cancelled, items,
                List.of(w.profile, w.passes, w.until.formatted(NewsTexts.day(letter.language(), letter.keptUntil().atStartOfDay()))),
                byClient ? w.backByClient : w.backByOwner.formatted(business), byClient ? w.see : null, w.why.formatted(business));
    }
}
