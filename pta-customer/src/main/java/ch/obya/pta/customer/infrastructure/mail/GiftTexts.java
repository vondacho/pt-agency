package ch.obya.pta.customer.infrastructure.mail;

import java.time.Period;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import ch.obya.pta.customer.domain.aggregate.Gift;

/**
 * A gift's words, in each of the portals' languages.
 *
 * @param offered what is offered: its name, how long it lasts, how many sessions
 */
public record GiftTexts(String language, String subject, String offers, String offered, String how, String use, String validity,
                        String why) {

    private static final ZoneId ZONE = ZoneId.of("Europe/Zurich");

    static GiftTexts of(Gift gift, String giver, String business) {
        var l = gift.language();
        var until = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(l)).format(gift.expiresAt().atZone(ZONE));
        var item = "%s (%s)".formatted(gift.item().name(), terms(l, gift.item()));
        return switch (l) {
            case "fr" -> new GiftTexts(l, "%s vous offre un cadeau chez %s".formatted(giver, business),
                    "%s vous offre chez %s :".formatted(giver, business), item,
                    "Tout est déjà réglé. Connectez-vous ou créez votre compte, et c’est à vous.",
                    "Recevoir mon cadeau",
                    "Ce lien fonctionne une seule fois, jusqu’au %s. La durée commence le jour où vous l’utilisez.".formatted(until),
                    "Vous recevez cet e-mail parce que %s nous a donné votre adresse pour vous faire ce cadeau. Si cela ne vous intéresse pas, ignorez-le : nous effacerons votre adresse.".formatted(giver));
            case "de" -> new GiftTexts(l, "%s schenkt Ihnen etwas bei %s".formatted(giver, business),
                    "%s schenkt Ihnen bei %s:".formatted(giver, business), item,
                    "Es ist bereits alles bezahlt. Melden Sie sich an oder erstellen Sie Ihr Konto, und es gehört Ihnen.",
                    "Geschenk annehmen",
                    "Dieser Link funktioniert ein einziges Mal, bis zum %s. Die Laufzeit beginnt an dem Tag, an dem Sie ihn benutzen.".formatted(until),
                    "Sie erhalten diese E-Mail, weil %s uns Ihre Adresse für dieses Geschenk gegeben hat. Kein Interesse? Dann ignorieren Sie sie: Wir löschen Ihre Adresse.".formatted(giver));
            case "es" -> new GiftTexts(l, "%s te hace un regalo en %s".formatted(giver, business),
                    "%s te regala en %s:".formatted(giver, business), item,
                    "Ya está todo pagado. Inicia sesión o crea tu cuenta, y es tuyo.",
                    "Recibir mi regalo",
                    "Este enlace funciona una sola vez, hasta el %s. La duración empieza el día en que lo uses.".formatted(until),
                    "Recibes este correo porque %s nos dio tu dirección para hacerte este regalo. Si no te interesa, ignóralo: borraremos tu dirección.".formatted(giver));
            case "pt" -> new GiftTexts(l, "Um presente de %s em %s".formatted(giver, business),
                    "%s oferece-lhe em %s:".formatted(giver, business), item,
                    "Já está tudo pago. Inicie sessão ou crie a sua conta, e é seu.",
                    "Receber o meu presente",
                    "Esta ligação funciona uma única vez, até %s. A duração começa no dia em que a usar.".formatted(until),
                    "Recebe este e-mail porque %s nos deu o seu endereço para lhe dar este presente. Se não lhe interessa, ignore-o: apagaremos o seu endereço.".formatted(giver));
            default -> new GiftTexts("en", "%s has a gift for you at %s".formatted(giver, business),
                    "%s offers you at %s:".formatted(giver, business), item,
                    "There is nothing to pay. Sign in or create your account, and it is yours.",
                    "Get my gift",
                    "This link works once, until %s. The duration starts the day you use it.".formatted(until),
                    "You receive this e-mail because %s gave us your address to give you this. Not interested? Ignore it: we will delete your address.".formatted(giver));
        };
    }

    /** E.g. 3 months, 10 sessions. */
    private static String terms(String language, Gift.Item item) {
        var p = Period.parse(item.duration());
        var years = p.getYears();
        var months = p.getMonths();
        var weeks = p.getDays() % 7 == 0 ? p.getDays() / 7 : 0;
        var n = years > 0 ? years : months > 0 ? months : weeks > 0 ? weeks : p.getDays();
        var unit = years > 0 ? 0 : months > 0 ? 1 : weeks > 0 ? 2 : 3;
        // one, several: year, month, week, day, session; then unlimited
        var words = switch (language) {
            case "fr" -> "an,ans,mois,mois,semaine,semaines,jour,jours,séance,séances,séances illimitées";
            case "de" -> "Jahr,Jahre,Monat,Monate,Woche,Wochen,Tag,Tage,Training,Trainings,unbegrenzte Trainings";
            case "es" -> "año,años,mes,meses,semana,semanas,día,días,sesión,sesiones,sesiones ilimitadas";
            case "pt" -> "ano,anos,mês,meses,semana,semanas,dia,dias,sessão,sessões,sessões ilimitadas";
            default -> "year,years,month,months,week,weeks,day,days,session,sessions,unlimited sessions";
        };
        var w = words.split(",");
        var sessions = item.sessions() == null ? w[10] : "%d %s".formatted(item.sessions(), w[item.sessions() == 1 ? 8 : 9]);
        return "%d %s, %s".formatted(n, w[unit * 2 + (n == 1 ? 0 : 1)], sessions);
    }
}
