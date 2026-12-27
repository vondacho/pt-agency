package ch.obya.pta.customer.infrastructure.mail;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import ch.obya.pta.customer.domain.aggregate.Reward;

/**
 * A reward's words, in each of the portals' languages. They do not say who the friend is.
 *
 * @param reason what the client did
 * @param reward what they get
 */
public record RewardTexts(String language, String subject, String reason, String reward, String how, String see, String why) {

    private static final ZoneId ZONE = ZoneId.of("Europe/Zurich");

    static RewardTexts of(Reward r, String language, String business) {
        var invited = r.source() == Reward.Source.INVITATION;
        var one = r.amount() == 1;
        var session = r.kind() == Reward.Kind.SESSION;
        var months = r.kind() == Reward.Kind.MONTHS;
        // the day the choice ends is over at midnight: the last whole day
        var from = r.from() == null ? null : day(language, r.from());
        var to = day(language, session ? r.chooseBefore().atZone(ZONE).toLocalDate().minusDays(1) : r.to());
        return switch (language) {
            case "fr" -> new RewardTexts(language, "Merci ! Voici votre récompense chez %s".formatted(business),
                    invited ? "Une personne que vous avez invitée chez %s a réservé sa séance. Merci ! Voici votre récompense :".formatted(business)
                            : "Une personne à qui vous avez fait un cadeau chez %s l’utilise. Merci ! Voici votre récompense :".formatted(business),
                    session ? "Une séance offerte, à choisir"
                            : "%s : %d %s".formatted(r.articleName(), r.amount(), months ? "mois offert" + (one ? "" : "s") : one ? "séance offerte" : "séances offertes"),
                    session ? "Choisissez-la dans Mon espace jusqu’au %s. Elle est ensuite valable un mois.".formatted(to)
                            : "C’est déjà dans Mon espace, du %s au %s.".formatted(from, to),
                    session ? "Choisir ma séance" : "Voir Mon espace",
                    "Vous recevez cet e-mail parce que vous êtes client de %s et que vous y avez fait venir quelqu’un.".formatted(business));
            case "de" -> new RewardTexts(language, "Danke! Ihre Belohnung bei %s".formatted(business),
                    invited ? "Jemand, den Sie zu %s eingeladen haben, hat ein Training gebucht. Vielen Dank! Hier ist Ihre Belohnung:".formatted(business)
                            : "Jemand, dem Sie bei %s etwas geschenkt haben, nutzt Ihr Geschenk. Vielen Dank! Hier ist Ihre Belohnung:".formatted(business),
                    session ? "Ein kostenloses Training Ihrer Wahl"
                            : "%s: %d %s".formatted(r.articleName(), r.amount(), months ? (one ? "Monat" : "Monate") + " gratis" : one ? "kostenloses Training" : "kostenlose Trainings"),
                    session ? "Wählen Sie es in «Mein Bereich» bis zum %s aus. Danach ist es einen Monat gültig.".formatted(to)
                            : "Sie finden es bereits in «Mein Bereich», gültig vom %s bis zum %s.".formatted(from, to),
                    session ? "Training auswählen" : "«Mein Bereich» öffnen",
                    "Sie erhalten diese E-Mail, weil Sie bei %s Kunde sind und jemanden mitgebracht haben.".formatted(business));
            case "es" -> new RewardTexts(language, "¡Gracias! Tu recompensa en %s".formatted(business),
                    invited ? "Una persona a la que invitaste a %s ha reservado su sesión. ¡Gracias! Esta es tu recompensa:".formatted(business)
                            : "Una persona a la que hiciste un regalo en %s lo está usando. ¡Gracias! Esta es tu recompensa:".formatted(business),
                    session ? "Una sesión gratis, a elegir"
                            : "%s: %d %s gratis".formatted(r.articleName(), r.amount(), months ? (one ? "mes" : "meses") : one ? "sesión" : "sesiones"),
                    session ? "Elígela en Mi espacio hasta el %s. Después es válida durante un mes.".formatted(to)
                            : "Ya está en Mi espacio, del %s al %s.".formatted(from, to),
                    session ? "Elegir mi sesión" : "Ver Mi espacio",
                    "Recibes este correo porque eres cliente de %s y has traído a alguien.".formatted(business));
            case "pt" -> new RewardTexts(language, "Obrigado! A sua recompensa em %s".formatted(business),
                    invited ? "Uma pessoa que convidou para %s reservou a sua sessão. Obrigado! Eis a sua recompensa:".formatted(business)
                            : "Uma pessoa a quem deu um presente em %s está a usá-lo. Obrigado! Eis a sua recompensa:".formatted(business),
                    session ? "Uma sessão grátis, à escolha"
                            : "%s: %d %s grátis".formatted(r.articleName(), r.amount(), months ? (one ? "mês" : "meses") : one ? "sessão" : "sessões"),
                    session ? "Escolha-a em O meu espaço até %s. Depois é válida durante um mês.".formatted(to)
                            : "Já está em O meu espaço, de %s a %s.".formatted(from, to),
                    session ? "Escolher a minha sessão" : "Ver O meu espaço",
                    "Recebe este e-mail porque é cliente de %s e trouxe alguém.".formatted(business));
            default -> new RewardTexts("en", "Thank you! Your reward at %s".formatted(business),
                    invited ? "Someone you invited to %s has booked their session. Thank you! Here is your reward:".formatted(business)
                            : "Someone you gave a gift to at %s is using it. Thank you! Here is your reward:".formatted(business),
                    session ? "One free session, of your choice"
                            : "%s: %d free %s".formatted(r.articleName(), r.amount(), months ? (one ? "month" : "months") : one ? "session" : "sessions"),
                    session ? "Choose it in My space until %s. It is then valid for one month.".formatted(to)
                            : "It is already in My space, from %s to %s.".formatted(from, to),
                    session ? "Choose my session" : "See My space",
                    "You receive this e-mail because you are a client of %s and brought someone.".formatted(business));
        };
    }

    private static String day(String language, LocalDate day) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(language)).format(day);
    }
}
