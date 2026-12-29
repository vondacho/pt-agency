package ch.obya.pta.customer.infrastructure.mail;

import java.util.Set;

import ch.obya.pta.customer.application.TeamMail.Role;

/** The words which welcome someone to a business's team, in each of the portals' languages. */
public record TeamTexts(String language, String subject, String welcome, String how, String workspace, String backOffice, String why) {

    static TeamTexts of(String language, String business, Set<Role> roles) {
        var coach = roles.contains(Role.COACH);
        var both = coach && roles.contains(Role.STAFF);
        return switch (language) {
            case "fr" -> new TeamTexts(language, "Vous travaillez maintenant pour %s".formatted(business),
                    (both ? "Vous faites maintenant partie de l’équipe de %s, comme coach et pour la gestion." : coach
                            ? "Vous faites maintenant partie de l’équipe de %s, comme coach."
                            : "Vous faites maintenant partie de l’équipe de %s, pour la gestion.").formatted(business),
                    "Connectez-vous avec cette adresse e-mail et votre mot de passe habituel. Rien ne change pour les autres entreprises avec lesquelles vous travaillez.",
                    "Mon espace coach", "Back-office",
                    "Vous recevez cet e-mail parce que %s vous compte dans son équipe. Ce n’est pas prévu ? Répondez à cet e-mail.".formatted(business));
            case "de" -> new TeamTexts(language, "Sie arbeiten jetzt für %s".formatted(business),
                    (both ? "%s hat Sie als Coach und für die Verwaltung ins Team aufgenommen." : coach ? "%s hat Sie als Coach ins Team aufgenommen."
                            : "%s hat Sie für die Verwaltung ins Team aufgenommen.").formatted(business),
                    "Melden Sie sich mit dieser E-Mail-Adresse und Ihrem gewohnten Passwort an. Für die anderen Unternehmen, mit denen Sie arbeiten, ändert sich nichts.",
                    "Mein Coach-Bereich", "Backoffice",
                    "Sie erhalten diese E-Mail, weil %s Sie ins Team aufgenommen hat. Das war nicht vorgesehen? Antworten Sie auf diese E-Mail.".formatted(business));
            case "es" -> new TeamTexts(language, "Ahora trabajas para %s".formatted(business),
                    (both ? "%s te ha añadido a su equipo, como coach y para la gestión." : coach ? "%s te ha añadido a su equipo, como coach."
                            : "%s te ha añadido a su equipo, para la gestión.").formatted(business),
                    "Inicia sesión con esta dirección de correo y tu contraseña habitual. Nada cambia para las demás empresas con las que trabajas.",
                    "Mi espacio de coach", "Back office",
                    "Recibes este correo porque %s te ha añadido a su equipo. ¿No estaba previsto? Responde a este correo.".formatted(business));
            case "pt" -> new TeamTexts(language, "Agora trabalha para %s".formatted(business),
                    (both ? "Faz agora parte da equipa de %s, como coach e para a gestão." : coach
                            ? "Faz agora parte da equipa de %s, como coach." : "Faz agora parte da equipa de %s, para a gestão.").formatted(business),
                    "Inicie sessão com este endereço de e-mail e a sua palavra-passe habitual. Nada muda para as outras empresas com que trabalha.",
                    "O meu espaço de coach", "Back office",
                    "Recebe este e-mail porque agora faz parte da equipa de %s. Não estava previsto? Responda a este e-mail.".formatted(business));
            default -> new TeamTexts("en", "You now work for %s".formatted(business),
                    (both ? "%s added you to its team, as a coach and for its back office." : coach ? "%s added you to its team, as a coach."
                            : "%s added you to its team, for its back office.").formatted(business),
                    "Sign in with this e-mail address and your usual password. Nothing changes for the other businesses you work with.",
                    "My coach workspace", "Back office",
                    "You receive this e-mail because %s added you to its team. Not expected? Reply to this e-mail.".formatted(business));
        };
    }
}
